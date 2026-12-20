"""Local Sign Aid pilot portal. Administration stays on the command line."""
import argparse
import collections
import contextlib
import hashlib
import json
import re
import secrets
import sqlite3
import struct
import threading
import time
import urllib.parse
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / "review" / "web"
DAY = 86400
MODEL = ROOT/"app/src/main/assets/catalogue.san"


def vocabulary(source):
    with source.open("rb") as f:
        version, count, _, _, _, _ = struct.unpack(">4i2f", f.read(24))
        if version != 0x53414e02 or count != 3215:
            raise ValueError("Unexpected classifier or vocabulary size")
        items = []
        for _ in range(count):
            length = struct.unpack(">H", f.read(2))[0]
            items.append(f.read(length).decode("ascii"))
        if len(set(word.lower() for word in items)) != count:
            raise ValueError("Ambiguous vocabulary")
        return sorted(items)


VOCAB = vocabulary(MODEL)
OTHER = ["Unlisted sign", "No signing"]
NONE = "No match"
CHOICES = {"intended": VOCAB + OTHER, "shown": [NONE] + VOCAB,
           "judgement": ["Meaning correct", "Meaning wrong", "Regional variation", "Unsure", "No suggestion"],
           "camera": ["Front", "Rear"], "handoff": ["Skipped", "Share worked", "Keyboard worked",
           "Share failed", "Keyboard failed", "Unexpected text"],
           "verdict": ["Needs changes", "Useful for further testing", "Unsure"]}
now = lambda: int(time.time())


def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()


def connect(path):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    db = sqlite3.connect(path, check_same_thread=False)
    db.row_factory = sqlite3.Row
    db.executescript("""
    PRAGMA secure_delete=ON;
    PRAGMA foreign_keys=ON;
    CREATE TABLE IF NOT EXISTS signups(id INTEGER PRIMARY KEY AUTOINCREMENT, email TEXT UNIQUE,
      token TEXT UNIQUE, expires INTEGER);
    CREATE TABLE IF NOT EXISTS invites(id INTEGER PRIMARY KEY AUTOINCREMENT, token TEXT UNIQUE,
      build TEXT, expires INTEGER);
    CREATE TABLE IF NOT EXISTS trials(id INTEGER PRIMARY KEY AUTOINCREMENT,
      reviewer INTEGER REFERENCES invites(id) ON DELETE CASCADE, build TEXT, created INTEGER,
      intended TEXT, shown TEXT, judgement TEXT, camera TEXT, handoff TEXT, verdict TEXT, notes TEXT);
    """)
    return db


def purge(db):
    with db:
        db.execute("DELETE FROM signups WHERE expires<=?", (now(),))
        db.execute("DELETE FROM invites WHERE expires<=?", (now(),))


def invite(db, build):
    token = secrets.token_urlsafe(32)
    with db:
        ident = db.execute("INSERT INTO invites(token,build,expires) VALUES (?,?,?)",
                           (digest(token), build, now()+14*DAY)).lastrowid
    return ident, token


def report(db, build, details=False):
    rows = db.execute("SELECT * FROM trials WHERE build=? ORDER BY id", (build,)).fetchall()
    supported = [r for r in rows if r["intended"] in VOCAB]
    other = [r for r in rows if r["intended"] in OTHER]
    result = dict(build=build, independent_release_review="REQUIRED", reviewers=len({r["reviewer"] for r in rows}),
                  supported=len(supported), exact=sum(r["shown"] == r["intended"] for r in supported),
                  declined=sum(r["shown"] == NONE for r in supported),
                  unsupported=len(other), false_suggestions=sum(r["shown"] != NONE for r in other),
                  judged=collections.Counter(r["judgement"] for r in rows),
                  handoff=collections.Counter(r["handoff"] for r in rows),
                  verdict_per_trial=collections.Counter(r["verdict"] for r in rows))
    if details:
        result["trials"] = [dict(r) for r in rows]
    return result


def validate(row):
    if set(row) != set(CHOICES) | {"consent", "notes", "build"} or row["consent"] is not True:
        raise ValueError
    if any(row[k] not in options for k, options in CHOICES.items()):
        raise ValueError
    if (row["shown"] == NONE) != (row["judgement"] == "No suggestion"):
        raise ValueError
    note = row["notes"]
    if not isinstance(note, str) or len(note) > 350 or re.search(r"@|https?://|\d{6}", note):
        raise ValueError


class Portal(ThreadingHTTPServer):
    def __init__(self, port, db, apk, origin=None):
        super().__init__(("127.0.0.1", port), Handler)
        self.origin = origin or "http://127.0.0.1:" + str(self.server_port)
        self.lock = threading.Lock()
        self.db = db
        self.apk = apk
        self.build = hashlib.sha256(apk).hexdigest()
        self.requests = collections.deque()

    def service_actions(self):
        if getattr(self, "next_purge", 0) < now():
            with self.lock:
                purge(self.db)
            self.next_purge = now()+3600


class Handler(BaseHTTPRequestHandler):
    timeout = 10

    def log_message(self, *args):
        pass  # No request, address, token or payload logs.

    def reply(self, status, body=None, mime="application/json"):
        if not isinstance(body, bytes):
            body = json.dumps(body if body is not None else {"ok": status == 200}).encode()
        self.send_response(status)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
        self.send_header("Content-Security-Policy", "default-src 'self'; object-src 'none'; "
                         "base-uri 'none'; frame-ancestors 'none'; form-action 'none'")
        if mime.endswith("android.package-archive"):
            self.send_header("Content-Disposition", 'attachment; filename="SignAid-pilot.apk"')
        # A closed/reloaded tab is routine. Avoid default socket tracebacks with client addresses.
        with contextlib.suppress(ConnectionError, TimeoutError):
            self.end_headers()
            self.wfile.write(body)

    def allowed(self):
        return self.headers.get("Host") == urllib.parse.urlsplit(self.server.origin).netloc

    def do_GET(self):
        if not self.allowed():
            return self.reply(403)
        routes = {"/": ("index.html", "text/html; charset=utf-8"), "/style.css": ("style.css", "text/css"),
                  "/pilot.js": ("pilot.js", "application/javascript"), "/mark.svg": ("mark.svg", "image/svg+xml")}
        if self.path not in routes:
            return self.reply(404)
        name, mime = routes[self.path]
        self.reply(200, (WEB / name).read_bytes(), mime)

    def do_POST(self):
        s = self.server
        if not self.allowed() or self.headers.get("Origin") != s.origin:
            return self.reply(403)
        if self.headers.get_content_type() != "application/json" or self.headers.get("Transfer-Encoding"):
            return self.reply(415)
        try:
            n = int(self.headers["Content-Length"])
            if n < 2 or n > 4096:
                return self.reply(413)
            row = json.loads(self.rfile.read(n))
            if not isinstance(row, dict):
                raise ValueError
            with s.lock, s.db:
                while s.requests and s.requests[0] < now()-60:
                    s.requests.popleft()
                if len(s.requests) >= 120:
                    return self.reply(429)
                s.requests.append(now())
                code, result = self.act(s, row)
        except (TypeError, ValueError, KeyError, RecursionError):
            return self.reply(400)
        except sqlite3.Error:
            return self.reply(503)
        if code == 200 and self.path == "/apk":
            return self.reply(200, s.apk, "application/vnd.android.package-archive")
        self.reply(code, result)

    def act(self, s, row):
        if self.path == "/join":
            if row.get("consent") is not True or set(row) != {"email", "consent"}:
                raise ValueError
            email = row["email"]
            if not isinstance(email, str) or len(email) > 254 or not re.fullmatch(
                    r"[A-Za-z0-9_+.-]+@[A-Za-z0-9.-]+\.[a-zA-Z]{2,}", email):
                raise ValueError
            secret = secrets.token_urlsafe(32)
            # A duplicate request neither exposes membership nor changes a previous withdrawal key.
            s.db.execute("INSERT OR IGNORE INTO signups(email,token,expires) VALUES (?,?,?)",
                         (email.lower(), digest(secret), now()+30*DAY))
            return 200, {"receipt": secret}
        token = self.headers.get("Authorization", "").removeprefix("Bearer ")
        if not re.fullmatch(r"[\w-]{43}", token):
            return 403, None
        key = digest(token)
        if self.path == "/leave":
            s.db.execute("DELETE FROM signups WHERE token=?", (key,))
            s.db.execute("DELETE FROM invites WHERE token=?", (key,))
            return 200, None
        user = s.db.execute("SELECT id FROM invites WHERE token=? AND build=? AND expires>?",
                            (key, s.build, now())).fetchone()
        if user is None:
            return 403, None
        if self.path == "/check":
            return 200, {"build": s.build, "size": len(s.apk), "choices": CHOICES}
        if row.get("build") != s.build:
            return 409, None
        if self.path == "/apk":
            return (200, None) if row.get("consent") is True else (400, None)
        if self.path != "/trial":
            return 404, None
        validate(row)
        s.db.execute("""INSERT INTO trials(reviewer,build,created,intended,shown,judgement,camera,handoff,verdict,notes)
                    VALUES (?,?,?,?,?,?,?,?,?,?)""",
                    (user["id"], s.build, now(), *(row[k] for k in CHOICES), row["notes"].strip()))
        return 200, {"saved": True}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("command", choices=["serve", "invite", "report", "signups", "revoke", "forget", "purge"])
    p.add_argument("--db", type=Path, default=ROOT/"private"/"review.sqlite3")
    p.add_argument("--apk", type=Path, default=ROOT/"dist"/"SignAid-pilot.apk")
    p.add_argument("--port", type=int, default=18765)
    p.add_argument("--origin", help="Public HTTPS origin for a separately configured reverse proxy")
    p.add_argument("--id", type=int)
    p.add_argument("--details", action="store_true")
    args = p.parse_args()
    if args.origin and not re.fullmatch(r"https://[A-Za-z0-9.-]+(:\d+)?", args.origin):
        p.error("Use an HTTPS origin without a path or trailing slash")
    with contextlib.closing(connect(args.db)) as db:
        purge(db)
        if args.command == "purge":
            return
        if args.command == "signups":
            for row in db.execute("SELECT id,email,expires FROM signups ORDER BY id"):
                print(json.dumps(dict(row)))
            return
        if args.command in ("revoke", "forget"):
            if not args.id:
                p.error("Specify --id")
            with db:
                table = "invites" if args.command == "revoke" else "signups"
                print("Removed", db.execute("DELETE FROM "+table+" WHERE id=?", (args.id,)).rowcount)
            return
        if not args.apk.is_file():
            p.error("Build the pilot first and copy it to dist/SignAid-pilot.apk")
        with zipfile.ZipFile(args.apk) as package:
            for asset in (MODEL, MODEL.with_name("phrases.bin"), MODEL.with_name("lexicon.bin"), MODEL.with_name("live.bin")):
                name = "assets/" + asset.name
                if name not in package.namelist() or package.read(name) != asset.read_bytes():
                    p.error("Model mismatch. Rebuild the APK for this portal.")
        apk = args.apk.read_bytes()
        build = hashlib.sha256(apk).hexdigest()
        if args.command == "serve":
            with Portal(args.port, db, apk, args.origin) as server:
                print("Review site", server.origin, flush=True)
                server.serve_forever()
        elif args.command == "invite":
            num, token = invite(db, build)
            origin = args.origin or "http://127.0.0.1:"+str(args.port)
            print(f"Invite {num} · valid for 14 days · {origin}/#review={token}")
        else:
            print(json.dumps(report(db, build, args.details), indent=2))


if __name__ == "__main__":
    main()
