"""Sums up run.py's output: one line per voice and variant.

  level   mean speech level of the chunks (dB, energy of 50 ms frames above -50 dB;
          relative between variants, not LUFS)
  spread  standard deviation of that level across chunks
  jump    mean level change from one chunk to the next: what is heard as "the next
          paragraph is suddenly louder"
  fade    mean level of the last fifth of a chunk's speech minus the first fifth:
          negative is "it gets quieter as it goes"
  worst   the most negative fade of any chunk
  tail    chunks ending in a short burst after a >= 0.5 s pause; a rough detector for
          the repeated last word, too coarse to tell variants apart in 2026-12: listen

usage: measure.py  (in $TTS_AB_WORK, after run.py)
"""
import glob
import os
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

OUT = Path(os.environ.get("TTS_AB_WORK", ".")) / "out"


def frames_db(x, sr, ms=50):
    n = sr * ms // 1000
    f = len(x) // n * n
    return 10 * np.log10(np.mean(x[:f].reshape(-1, n) ** 2, 1) + 1e-12)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    for voice in sorted(p.name for p in OUT.iterdir() if p.is_dir()):
        print(f"== {voice}")
        print(f"{'variant':18} {'level':>6} {'spread':>6} {'jump':>5} {'fade':>5} {'worst':>6} {'tail':>5} {'sec':>6}")
        for v in sorted(p.name for p in (OUT / voice).iterdir() if p.is_dir()):
            levels, fades, tails, secs = [], [], 0, 0.0
            for w in sorted(glob.glob(str(OUT / voice / v / "*.wav"))):
                x, sr = sf.read(w, dtype="float32")
                secs += len(x) / sr
                d = frames_db(x, sr)
                speech = d[d > -50]
                levels.append(10 * np.log10(np.mean(10 ** (speech / 10))))
                k = max(1, len(speech) // 5)
                fades.append(np.mean(speech[-k:]) - np.mean(speech[:k]))
                voiced = np.where(d > -45)[0]
                if len(voiced):
                    gaps = np.where(np.diff(voiced) >= 10)[0]
                    if len(gaps) and (voiced[-1] - voiced[gaps[-1] + 1]) * 0.05 < 1.2:
                        tails += 1
            levels = np.array(levels)
            print(f"{v:18} {levels.mean():6.1f} {levels.std():6.1f} {np.mean(np.abs(np.diff(levels))):5.1f} "
                  f"{np.mean(fades):5.1f} {min(fades):6.1f} {tails:5d} {secs:6.0f}")


if __name__ == "__main__":
    main()
