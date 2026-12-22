"""What the experiment scripts in this folder share: the request the app effectively makes,
and how silence is measured. Setup of the PC server is in run.py's header."""
import base64
import io
import json
import urllib.error
import urllib.request
from pathlib import Path

import numpy as np
import soundfile as sf

ASSETS = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "assets" / "voices"
SAMPLE_RATE = 44100
# The two backbones, one server each (run.py's header): the app's, and the edit model
# that alone understands the pause markers.
PTQ, EDIT = "http://127.0.0.1:19191", "http://127.0.0.1:19192"
# The condition row the app sends with every chunk (tts_jni.cpp, condition_buckets).
COND = {"loudness": -19, "fmax": 18000}
SILENT_DB = -45


def units(text: str) -> int:
    """The app's length measure: a CJK character is one, any other word four."""
    cjk = sum(1 for c in text if "\u3400" <= c <= "\u9fff")
    latin = "".join(" " if "\u3400" <= c <= "\u9fff" else c for c in text).split()
    return cjk + 4 * sum(1 for w in latin if any(ch.isalnum() for ch in w))


def embedding(voice: str) -> str:
    """One of the app's voices (assets/voices/<voice>.npy), as the server takes it."""
    return base64.b64encode((ASSETS / f"{voice}.npy").read_bytes()).decode()


def generate(server: str, text: str, language: str, voice: str, seed: int, laci: bool = True,
             max_tokens: int | None = None) -> bytes:
    """One chunk as a wav, asked for the way the app asks: embedding voice, condition row,
    the same token budget."""
    body = dict(
        text=text, language=language, speaker_embedding_base64=embedding(voice), speaker_mode="embedding",
        seed=seed, stream=False, format="wav", condition_values=COND, laci=laci, short_text="off",
        max_tokens=max_tokens or min(30 + 7 * units(text), 2000),
    )
    request = urllib.request.Request(f"{server}/v2/generate", json.dumps(body).encode(),
                                     {"Content-Type": "application/json"})
    try:
        return urllib.request.urlopen(request, timeout=1800).read()
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{server}: {e.code} {e.read()[:300]!r}")


def read_audio(source) -> tuple[np.ndarray, int]:
    """A wav (path or bytes), or a raw .pcm file from the phone's speech cache (16-bit mono)."""
    if isinstance(source, bytes):
        return sf.read(io.BytesIO(source), dtype="float32")
    path = Path(source)
    if path.suffix == ".pcm":
        return np.fromfile(path, dtype="<i2").astype(np.float32) / 32768, SAMPLE_RATE
    return sf.read(path, dtype="float32")


def silence(x: np.ndarray, sr: int) -> dict:
    """Lead and tail silence and the longest pause inside, in ms (10 ms frames below -45 dB)."""
    frame = sr // 100
    n = len(x) // frame
    db = 10 * np.log10(np.mean(x[:n * frame].reshape(n, frame) ** 2, axis=1) + 1e-12)
    voiced = np.where(db > SILENT_DB)[0]
    if len(voiced) == 0:
        return dict(lead=n * 10, tail=0, longest=0, seconds=round(len(x) / sr, 2))
    longest = run = 0
    for quiet in db[voiced[0]:voiced[-1] + 1] <= SILENT_DB:
        run = run + 1 if quiet else 0
        longest = max(longest, run)
    return dict(lead=int(voiced[0] * 10), tail=int((n - 1 - voiced[-1]) * 10), longest=longest * 10,
                seconds=round(len(x) / sr, 2))
