"""Read a bounded prefix of MM-WLAuslan without ever unpickling external objects."""
import argparse
import gzip
import io
import json
import pickletools
import struct
from pathlib import Path

import numpy as np


class Parts(io.RawIOBase):
    def __init__(self, path):
        super().__init__()
        self.files = iter([path] if path.is_file() else
                          sorted(path.glob("*.part"), key=lambda p: int(p.stem)))
        self.current = None
        self.index = 0

    def readable(self):
        return True

    def readinto(self, buf):
        while True:
            if not self.current:
                path = next(self.files, None)
                if path is None:
                    return 0
                if path.suffix == ".part" and int(path.stem) != self.index:
                    raise ValueError("Gap in compressed archive")
                self.index += 1
                self.current = path.open("rb")
            n = self.current.readinto(buf)
            if n:
                return n
            self.current.close()
            self.current = None

    def close(self):
        if self.current:
            self.current.close()
        super().close()


def clips(stream, labels, *, min_frames=5):
    # Only read literal IDs and f8 data from this specific published format.
    # No pickle.load, class resolution, code execution or imports from the data.
    key = None
    try:
        for op, value, _ in pickletools.genops(stream):
            if op.name == "SHORT_BINUNICODE" and value.isdigit():
                key = value
            if op.name != "BYTEARRAY8":
                continue
            if key not in labels or len(value) % (136*3*8):
                raise ValueError("Unrecognised pose record or missing training label")
            pose = np.frombuffer(value, dtype="<f8").reshape(-1, 136, 3)
            if not min_frames <= len(pose) <= 1000 or not np.isfinite(pose).all():
                raise ValueError("Bad coordinates")
            yield key, labels[key], pose
            key = None
    except EOFError:
        # A prefix ends part way through a gzip stream. Never use the last partial record.
        return


def extract(source, label_file, target, limit):
    labels = json.loads(label_file.read_text(encoding="utf-8"))
    ids = set()
    with io.BufferedReader(Parts(source)) as parts, gzip.GzipFile(fileobj=parts) as data, target.open("wb") as out:
        for key, label, pose in clips(data, labels):
            if key in ids:
                raise ValueError("Duplicate clip")
            ids.add(key)
            # Body anchor, shoulders, elbows, wrists. Hand samples ordered wrist then finger tips/bases.
            indices = [0, 5, 6, 7, 8, 9, 10]
            for start in (94, 115):
                indices.extend(start+i for i in (0, 4, 5, 8, 9, 12, 16, 17, 20))
            a = pose[:, indices, :2].astype(">f4")
            name = label.encode("ascii")
            out.write(struct.pack(">iiH", int(key), len(pose), len(name)))
            out.write(name)
            out.write(a.tobytes())
            if len(ids) >= limit:
                break
    if len(ids) < limit:
        raise ValueError(f"Only {len(ids)} complete training clips. Need {limit}.")
    print(len(ids), "clips extracted")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("poses", type=Path)
    parser.add_argument("labels", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--count", type=int, default=2160)
    args = parser.parse_args()
    extract(args.poses, args.labels, args.output, args.count)
