"""LACI alignment guard on and off, on real book chunks: same text, same seed per chunk.

A chunk where the two differ is one the guard stepped in on (a skip, a stall, reading
past the end); listen to both. 2026-12: 11 of 12 Chinese chunks came out identical, one
lost a 6.5 s stall; 0 of 12 English chunks were touched (docs/design.md, 调参记录).

usage: laci.py <voice> <language> <chunks.txt> <first> <count>
  e.g. laci.py zh_male_1 cmn "<book>.spoken.txt" 7 12
Writes $TTS_AB_WORK/out/laci/<voice>/{plain,laci}/NN.wav. Needs the app's backbone on PTQ.
"""
import json
import os
import sys
import time
from pathlib import Path

from common import PTQ, generate, read_audio

OUT = Path(os.environ.get("TTS_AB_WORK", ".")) / "out" / "laci"


def main():
    voice, language, chunks_file, first, count = sys.argv[1:6]
    chunks = Path(chunks_file).read_text(encoding="utf-8").splitlines()[int(first):int(first) + int(count)]
    for laci in (False, True):
        folder = OUT / voice / ("laci" if laci else "plain")
        folder.mkdir(parents=True, exist_ok=True)
        for i, text in enumerate(chunks):
            wav = folder / f"{i:02d}.wav"
            if wav.exists():
                continue
            started = time.time()
            wav.write_bytes(generate(PTQ, text, language, voice, seed=1000 + i, laci=laci))
            x, sr = read_audio(wav)
            print(json.dumps(dict(laci=laci, chunk=i, compute=round(time.time() - started, 1),
                                  seconds=round(len(x) / sr, 2), text=text[:30]), ensure_ascii=False), flush=True)
    for i in range(len(chunks)):
        a, _ = read_audio(OUT / voice / "plain" / f"{i:02d}.wav")
        b, sr = read_audio(OUT / voice / "laci" / f"{i:02d}.wav")
        same = len(a) == len(b) and float(abs(a - b).max()) < 1e-3
        print(f"chunk {i:02d}: {'same' if same else f'differs ({len(a) / sr:.1f} s -> {len(b) / sr:.1f} s)'}")


if __name__ == "__main__":
    main()
