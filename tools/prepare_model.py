#!/usr/bin/env python3
"""Fetch or verify the original AutoVision model used in WAiNK 1.0."""

from hashlib import sha256
from pathlib import Path
from tempfile import NamedTemporaryFile
from urllib.request import urlopen

MODEL = Path(__file__).resolve().parents[1] / "assets/car_classifier.tflite"
URL = "https://github.com/bmoldo/carvision/releases/download/v5.13.0/car_classifier.tflite"
DIGEST = "dc194f500890f7aaa96f80222fed246784cffed052e3dc173f6bfc4ac0edb825"


def verify(path):
    h = sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(block)
    if h.hexdigest() != DIGEST:
        raise SystemExit(f"Unexpected AutoVision model checksum at {path}. See README.md.")


def main():
    if MODEL.is_file():
        verify(MODEL)
        return
    print("Fetching AutoVision v5.13.0 from its original release")
    with NamedTemporaryFile(dir=MODEL.parent, delete=False) as temp:
        path = Path(temp.name)
    try:
        with urlopen(URL, timeout=90) as src, path.open("wb") as out:
            for block in iter(lambda: src.read(1024 * 1024), b""):
                out.write(block)
        verify(path)
        path.replace(MODEL)
    finally:
        if path.exists():
            path.unlink()


if __name__ == "__main__":
    main()
