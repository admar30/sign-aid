"""Extract train and validation records for camera 3. Never unpickle dataset code."""
import argparse
import gzip
import io
import json
import struct
import subprocess
import time
from collections import Counter
from pathlib import Path

from poses import Parts, clips

ROOT = Path(__file__).resolve().parents[1]


class GrowingParts(Parts):
    """Allow feature extraction to overlap a resumable, ordered range download."""
    def __init__(self, path, size):
        super().__init__(path)
        self.files = self.follow(path, size)

    def follow(self, path, size):
        for i, offset in enumerate(range(0, size, 20_000_000)):
            file = path / f"{i}.part"
            length = min(size - offset, 20_000_000)
            deadline = time.monotonic() + 2400
            while not file.is_file() or file.stat().st_size != length:
                if time.monotonic() > deadline:
                    raise TimeoutError(file)
                time.sleep(2)
            yield file


def labels(folder):
    train, valid = (json.loads((folder / name).read_text(encoding="utf8"))
                    for name in ("train.dat", "valid.dat"))
    if train.keys() & valid.keys() or set(train.values()) != set(valid.values()):
        raise ValueError("Inconsistent training and validation splits")
    if len(train) != 38580 or len(valid) != 6430 or len(set(train.values())) != 3215:
        raise ValueError("Unexpected dataset size")
    for rows, expected in ((train,12), (valid,2)):
        if set(Counter(rows.values()).values()) != {expected}:
            raise ValueError("Unexpected examples per class")
    return train, valid


def run(folder, source, wait):
    train, valid = labels(folder)
    all_labels = train | valid
    out = folder / "all.features"
    seen = set()
    positions = [0, 5, 6, 7, 8, 9, 10] + list(range(94,136))
    parts = GrowingParts(source, 5895123159) if wait else Parts(source)
    process = subprocess.Popen(["java", "-Xmx768m", "-cp", str(folder/"fit"),
                                "au.signaid.pilot.Encode", str(out)], stdin=subprocess.PIPE)
    with process, process.stdin as sink, io.BufferedReader(parts) as stream, gzip.GzipFile(fileobj=stream) as archive:
        for key, gloss, pose in clips(archive, all_labels):
            if key in seen:
                raise ValueError("Duplicate clip")
            seen.add(key)
            sink.write(struct.pack(">ii", int(key), len(pose)))
            sink.write(pose[:, positions, :2].astype("<f4").tobytes())
        archive.read(1)  # consume the gzip footer, checking CRC on the complete archive
        sink.write(struct.pack(">i", -1))
    if process.returncode or seen != all_labels.keys():
        raise ValueError(f"Missing {len(all_labels.keys()-seen)} records or failed feature encoding")
    print(f"Verified {len(train)} training IDs and {len(valid)} distinct validation IDs", flush=True)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--folder",type=Path,default=ROOT/".local")
    p.add_argument("--source",type=Path)
    p.add_argument("--wait",action="store_true")
    args=p.parse_args()
    run(args.folder, args.source or args.folder/"front", args.wait)
