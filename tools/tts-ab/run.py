"""A/B of ZONOS3 prompt conditioning on real book chunks, on a PC.

Every variant reads the same consecutive chunks with the same seed per chunk, so the only
difference between variants is the prompt. Writes one wav per chunk, one joined wav per
variant for listening, and metrics.csv; `measure.py` then sums the variants up. The
2026-12 results and the decision are in docs/design.md (实时朗读 > 调参记录).

Setup (Windows; any machine with a C++ toolchain works the same way):
  1. Build the upstream runtime third_party/zonos3/servers/ggml on the host with CMake +
     Ninja, -DGGML_NATIVE=ON -DBUILD_TESTING=OFF. With MinGW add
     -DCMAKE_C_FLAGS=-Wa,-muse-unaligned-vector-move (same for CXX), or AVX code
     segfaults on MinGW's 16-byte stack alignment. The textnorm library is looked for as
     textnorm/release/zyphra_textnorm.lib: copy libzyphra_textnorm.a to that name.
  2. Models into $TTS_AB_WORK/models from Zyphra's HF repo at the revision the app pins
     (ModelPack): backbone-ptq.gguf, zac-keep2.gguf; for variant D backbone-ptq-edit.gguf.
     Preset voices' reference codes (<voice>.codes.npy) are on HF next to the presets.
     Our Chinese voices have none: resample the source clip to 44.1 kHz mono float32
     (soxr), save as .npy, and run
       zac-encoder-cli zac-encoder.gguf ssl-teacher.gguf --audio clip.npy out.codes.npy --cpu
     (the encoder pair is 5.5 GB of RAM: run it on its own, then start the servers).
  3. One server per backbone, one at a time on a 16 GB machine:
       zonos3-server models/backbone-ptq.gguf --zac models/zac-keep2.gguf \
         --host 127.0.0.1 --port 19191 --cpu --batch 1
     (backbone-ptq-edit.gguf on 19192 for variant D). Keep the encoder files out of
     models/ while serving, or the server loads them as well.
  4. Chunks: BookReportTest writes app/build/reports/books/<book>.spoken.txt, one chunk
     per line exactly as the app sends it to the model.

usage: run.py <voice-tag> <language> <chunks.txt> <first> <count> <variant>...
  e.g. run.py zh_male_1 cmn "<book>.spoken.txt" 7 12 A_embed_unknown B_embed_cond
"""
import base64, csv, json, os, sys, time, urllib.error, urllib.request
from pathlib import Path

import numpy as np
import soundfile as sf

WORK = Path(os.environ.get("TTS_AB_WORK", "."))
M = WORK / "models"
OUT = WORK / "out"
ASSETS = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "assets" / "voices"

VOICES = {
    # tag: (embedding .npy, reference codes .npy)
    "zh_male_1": (ASSETS / "zh_male_1.npy", M / "voices" / "zh_male_1.codes.npy"),
    "zh_female_1": (ASSETS / "zh_female_1.npy", M / "voices" / "zh_female_1.codes.npy"),
    "en_rupert": (ASSETS / "en_rupert.npy", M / "voices" / "Rupert_en-British_M_1.codes.npy"),
    "en_savannah": (ASSETS / "en_savannah.npy", M / "voices" / "Savannah_en-American_F_1.codes.npy"),
}

# What the app sends today: -19 LUFS and 18 kHz, rate unknown.
COND = {"loudness": -19, "fmax": 18000}
PTQ, EDIT = "http://127.0.0.1:19191", "http://127.0.0.1:19192"
VARIANTS = {
    "A_embed_unknown": dict(server=PTQ, mode="embedding", cond=None),
    "B_embed_cond": dict(server=PTQ, mode="embedding", cond=COND),
    "C_ref_cond": dict(server=PTQ, mode="reference", cond=COND),
    "D_ref_cond_start": dict(server=EDIT, mode="reference", cond=COND, start=True),
}


def units(text: str) -> int:
    # The app's measure: a CJK character is one unit, a Latin word four.
    cjk = sum(1 for c in text if "\u3400" <= c <= "\u9fff")
    words = len([w for w in "".join(" " if "\u3400" <= c <= "\u9fff" else c for c in text).split() if any(ch.isalnum() for ch in w)])
    return cjk + 4 * words


def synth(variant: str, voice: str, lang: str, text: str, seed: int, wav: Path) -> float:
    v = VARIANTS[variant]
    emb, codes = VOICES[voice]
    req = dict(text=text, language=lang, seed=seed, stream=False, format="wav",
               max_tokens=min(30 + 7 * units(text), 2000), speaker_mode=v["mode"])
    if v["mode"] == "embedding":
        req["speaker_embedding_base64"] = base64.b64encode(emb.read_bytes()).decode()
    else:
        req["speaker_reference_codes"] = np.load(codes).astype(int).tolist()
    if v["cond"]:
        req["condition_values"] = v["cond"]
    if v.get("start"):
        req["start_immediately"] = True
    t = time.time()
    r = urllib.request.Request(v["server"] + "/v2/generate", data=json.dumps(req).encode(),
                               headers={"Content-Type": "application/json"})
    try:
        body = urllib.request.urlopen(r, timeout=1800).read()
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{variant} {voice} seed {seed} failed: {e.code} {e.read()[:500]}")
    wav.write_bytes(body)
    return time.time() - t


def measure(wav: Path, text: str):
    x, sr = sf.read(wav, dtype="float32")
    dur = len(x) / sr
    # Level of the speech: RMS over 50 ms frames louder than -50 dB, so pauses do not
    # pull it down. Relative between variants, not a broadcast LUFS figure.
    f = len(x) // (sr // 20) * (sr // 20)
    fr = x[:f].reshape(-1, sr // 20)
    fdb = 10 * np.log10(np.mean(fr ** 2, axis=1) + 1e-12)
    sp = fdb[fdb > -50]
    lufs = 10 * np.log10(np.mean(10 ** (sp / 10))) if len(sp) else float("nan")
    # Loudness of each second (RMS of speech frames), to see the fade within a chunk.
    sec = [x[i:i + sr] for i in range(0, len(x) - sr // 2, sr)]
    db = [20 * np.log10(np.sqrt(np.mean(s ** 2)) + 1e-9) for s in sec]
    voiced = [d for d in db if d > -45]
    head = float(np.mean(voiced[:3])) if len(voiced) >= 3 else float("nan")
    tail = float(np.mean(voiced[-3:])) if len(voiced) >= 6 else float("nan")
    return dict(seconds=round(dur, 2), level_db=round(float(lufs), 1), first3s_db=round(head, 1), last3s_db=round(tail, 1),
                fade_db=round(tail - head, 1), units_per_s=round(units(text) / dur, 2) if dur else 0)


def main():
    voice, lang, chunks_file, first, count, *variants = sys.argv[1:]
    chunks = Path(chunks_file).read_text(encoding="utf-8").splitlines()[int(first):int(first) + int(count)]
    rows = []
    for variant in variants:
        d = OUT / voice / variant
        d.mkdir(parents=True, exist_ok=True)
        joined = []
        for i, text in enumerate(chunks):
            wav = d / f"{i:02d}.wav"
            took = synth(variant, voice, lang, text, 1000 + i, wav) if not wav.exists() else 0.0
            m = measure(wav, text)
            rows.append(dict(voice=voice, variant=variant, chunk=i, compute_s=round(took, 1), **m, text=text[:40]))
            print(rows[-1], flush=True)
            x, sr = sf.read(wav, dtype="float32")
            joined.append(x)
        sf.write(OUT / voice / f"{variant}.wav", np.concatenate(joined), sr, subtype="PCM_16")
    path = OUT / "metrics.csv"
    new = not path.exists()
    with open(path, "a", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        if new:
            w.writeheader()
        w.writerows(rows)


if __name__ == "__main__":
    main()
