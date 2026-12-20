import hashlib
import json
from pathlib import Path
import threading
import tempfile
import unittest
import urllib.request
import urllib.error
from server import Portal, invite, connect, report, purge, digest, now, VOCAB


class PortalTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.db = connect(Path(cls.tmp.name)/"test.db")
        cls.server = Portal(0, cls.db, b"fixture")
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.thread.join()
        cls.server.server_close()
        cls.db.close()
        cls.tmp.cleanup()

    def setUp(self):
        self.build = self.server.build
        self.ident, self.token = invite(self.db, self.build)
        self.row = dict(intended="Orange", shown="Orange", judgement="Meaning correct", camera="Front",
                        handoff="Skipped", verdict="Needs changes", consent=True, notes="", build=self.build)

    def tearDown(self):
        with self.db:
            self.db.execute("DELETE FROM invites")
            self.db.execute("DELETE FROM signups")

    def call(self, path, data=None, token=None, origin=None):
        headers = {"Content-Type": "application/json", "Origin": origin or self.server.origin}
        if token:
            headers["Authorization"] = "Bearer " + token
        req = urllib.request.Request(self.server.origin+path, headers=headers,
                                     data=json.dumps(data).encode() if data is not None else None)
        try:
            with urllib.request.urlopen(req, timeout=4) as response:
                self.assertEqual(response.headers["Cache-Control"], "no-store")
                return response.status, response.read()
        except urllib.error.HTTPError as e:
            return e.code, e.read()

    def test_private_routes_are_closed(self):
        for path in ("/apk", "/check", "/trial", "/../private/review.sqlite3"):
            self.assertEqual(self.call(path)[0], 404)
            self.assertEqual(self.call(path, {})[0], 403)
        self.assertEqual(self.call("/check", {}, self.token, "https://invalid.example")[0], 403)
        self.assertNotIn(self.token.encode(), self.call("/")[1])

    def test_apk_bound_to_build_and_consent(self):
        self.assertEqual(self.call("/apk", {"build":self.build}, self.token)[0], 400)
        self.assertEqual(self.call("/apk", {"build":"wrong","consent":True}, self.token)[0], 409)
        self.assertEqual(self.call("/apk", {"build":self.build,"consent":True}, self.token), (200,b"fixture"))
        self.assertEqual(json.loads(self.call("/check", {}, self.token)[1])["build"], hashlib.sha256(b"fixture").hexdigest())

    def test_expired_token(self):
        with self.db:
            self.db.execute("UPDATE invites SET expires=?", (now()-1,))
        self.assertEqual(self.call("/check", {}, self.token)[0], 403)
        purge(self.db)
        self.assertEqual(self.db.execute("SELECT count(*) FROM invites").fetchone()[0],0)

    def test_no_unconsented_or_malformed_feedback(self):
        for change in [dict(consent=False),dict(notes="x@example.com"),dict(video="data"),
                       dict(shown="No match"),dict(intended="made up"),dict(notes="x"*351)]:
            self.assertEqual(self.call("/trial", self.row | change, self.token)[0], 400)
        self.assertEqual(report(self.db,self.build)["reviewers"],0)

    def test_counts_and_withdrawal(self):
        for change in [{},dict(shown="No match", judgement="No suggestion"),
                       dict(intended="Unlisted sign", judgement="Meaning wrong")]:
            self.assertEqual(self.call("/trial", self.row | change, self.token)[0],200)
        summary = report(self.db,self.build)
        self.assertEqual([summary[k] for k in ["supported","exact","declined","unsupported",
                                              "false_suggestions","reviewers"]],[2,1,1,1,1,1])
        self.assertEqual(self.call("/leave", {}, self.token)[0],200)
        self.assertEqual(report(self.db,self.build)["reviewers"],0)
        self.assertEqual(self.call("/check", {}, self.token)[0],403)

    def test_signup_separate_and_deletable(self):
        data = {"email":"test@example.org","consent":True}
        self.assertEqual(self.call("/join", data | {"consent":False})[0],400)
        receipt = json.loads(self.call("/join",data)[1])["receipt"]
        self.call("/join", data)
        self.assertEqual(self.db.execute("SELECT token FROM signups").fetchall()[0][0],digest(receipt))
        self.assertEqual(self.call("/check",{},receipt)[0],403)
        self.call("/leave",{},receipt)
        self.assertEqual(self.db.execute("SELECT count(*) FROM signups").fetchone()[0],0)

    def test_vocab_matches_apk_model(self):
        self.assertEqual(len(set(VOCAB)),3215)
        self.assertIn("Auslan",VOCAB)
        self.assertIn("Bedframe",VOCAB)
        self.assertIn("Animal",VOCAB)
        current = json.loads(self.call("/check",{},self.token)[1])["choices"]
        self.assertEqual(current["intended"][:-2],VOCAB)
        self.assertEqual(current["shown"][1:],VOCAB)
        self.assertEqual(self.call("/trial", self.row | dict(intended="Animal",shown="Animal"),self.token)[0],200)

    def test_submits_real_qualifiers_and_refuses_invented_labels(self):
        for label in ("Station (railway)", "Turn on (start)", "Doorbell (flashing light)"):
            trial = self.row | dict(intended=label,shown=label)
            self.assertEqual(self.call("/trial",trial,self.token)[0],200)
        self.assertEqual(report(self.db,self.build)["exact"],3)
        self.assertEqual(self.call("/trial",self.row | dict(shown="Invented label"),self.token)[0],400)

    def test_feedback_excluded_from_new_build_totals(self):
        self.assertEqual(self.call("/trial",self.row,self.token)[0],200)
        self.assertEqual(report(self.db,"different-build")["reviewers"],0)
        self.assertEqual(report(self.db,"different-build")["supported"],0)


if __name__ == "__main__":
    unittest.main()
