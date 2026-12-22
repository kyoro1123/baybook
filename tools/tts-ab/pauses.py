"""How long the model pauses between two sentences joined by a space or by one of the
edit backbone's pause markers (U+E004 half a second, U+E005 one, U+E006 two).

2026-12 medians over 5 seeds: space 520 ms (en) / 680 ms (zh); 1 s marker 690 / 930 ms;
too small and too uneven to be worth the edit backbone's 660 MB download, so the app
uses the silence prefill instead (docs/design.md, 段与段之间的停顿). Worth running again
when Zyphra ships a new backbone.

usage: pauses.py [seeds]     Needs backbone-ptq-edit.gguf served on EDIT (port 19192).
"""
import sys

import numpy as np

from common import EDIT, generate, read_audio, silence

CASES = [
    ("en_rupert", "en_us", "He nodded once more and turned back to the window.", "The rain had not stopped all evening."),
    ("zh_male_1", "cmn", "他又点了点头，转身看向窗外。", "雨一整晚都没有停。"),
]
JOINS = {"space": " ", "0.5s": "\ue004 ", "1s": "\ue005 ", "2s": "\ue006 "}


def main():
    seeds = int(sys.argv[1]) if len(sys.argv) > 1 else 5
    for voice, language, a, b in CASES:
        for name, join in JOINS.items():
            gaps = [silence(*read_audio(generate(EDIT, a + join + b, language, voice, seed, max_tokens=400)))["longest"]
                    for seed in range(seeds)]
            print(f"{voice:10s} {name:6s} break ms {gaps}  median {int(np.median(gaps))}", flush=True)


if __name__ == "__main__":
    main()
