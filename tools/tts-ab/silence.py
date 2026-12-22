"""Silence at the start and end of each chunk, and between consecutive chunks, for a
folder of wavs from these scripts or of .pcm files out of the phone's speech cache.

What the paragraph pauses were tuned with (2026-12): between chunks a listener hears
one chunk's tail plus the next one's lead. With the app's prefill a chunk opening a
paragraph leads by ~0.9-1.0 s, a continuation by ~0.5 s; the prefill is true silence
(about -84 dB, so no click).

The phone's cache, from a debug build (files are named by content hash, so sort by
time to get playing order; play a few chunks first):
  adb exec-out run-as app.baybook sh -c "cd files/speech && tar c ." > speech.tar
  mkdir speech && tar xf speech.tar -C speech
  python silence.py --newest 10 speech/*

usage: silence.py [--newest N] <folder>...
"""
import sys
from pathlib import Path

from common import read_audio, silence


def files(folders, newest):
    found = [f for d in folders for f in Path(d).glob("*") if f.suffix in (".wav", ".pcm")]
    if newest:
        return sorted(found, key=lambda f: f.stat().st_mtime)[-newest:]
    return sorted(found)


def main():
    args = sys.argv[1:]
    newest = 0
    if args[:1] == ["--newest"]:
        newest, args = int(args[1]), args[2:]
    rows = [(f, silence(*read_audio(f))) for f in files(args, newest)]
    for f, s in rows:
        print(f"{f.name[-16:]:>16}  {s['seconds']:5.1f} s  lead {s['lead']:4d}  tail {s['tail']:4d}  longest inside {s['longest']:4d} ms")
    gaps = [a["tail"] + b["lead"] for (_, a), (_, b) in zip(rows, rows[1:])]
    if gaps:
        print("between chunks, ms:", gaps)


if __name__ == "__main__":
    main()
