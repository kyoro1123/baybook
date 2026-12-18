<div align="center">

<img src="docs/images/icon.png" width="128" alt="Baybook icon: a startled beagle" />

# Baybook

**Your e-books, read aloud. No cloud, no account — just a beagle in your phone.**

**English** · [简体中文](README.zh-CN.md)

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#will-it-run-on-my-phone)
[![100% on-device](https://img.shields.io/badge/voice%20%26%20translation-100%25%20on--device-E5A55D)](#privacy)
[![English · 中文](https://img.shields.io/badge/UI-English%20·%20中文-D9D4CB)](#)
[![Build](https://github.com/kyoro1123/baybook/actions/workflows/android.yml/badge.svg)](https://github.com/kyoro1123/baybook/actions/workflows/android.yml)

[**Download the APK**](https://github.com/kyoro1123/baybook/releases/latest) · [How it works](docs/design.md)

<br />

<img src="docs/images/library_en.png" width="200" alt="Library" />&nbsp;
<img src="docs/images/reader_en.png" width="200" alt="Listening with the text following along" />&nbsp;
<img src="docs/images/reader_translation_en.png" width="200" alt="Tap translate to see the paragraph in English" />&nbsp;
<img src="docs/images/settings_en.png" width="200" alt="Settings" />

</div>

---

## Any EPUB is now an audiobook

Drop in an EPUB and hit play. Baybook turns the text into speech right there on your phone, sentence by sentence, as you listen. There's nothing to convert ahead of time and nothing to upload. Tap any sentence and it starts reading from there.

### 🎧 Read a page, listen a chapter, never lose your place

- The sentence being read lights up, and the page glides along with the voice.
- Touch the text and the voice waits for you. Let go and it picks up right where you stopped.
- Keeps going with the screen off. Play/pause from your lock screen, notification shade or headphones, with the book's cover on show.

### 🗣️ Real voices, not robot voices

- Five Chinese voices, including Beijing and Sichuan accents, plus British and American English.
- Each book keeps its own narrator, and you can preview a voice before you pick it.
- Speed it up to 2× without the chipmunk effect, or set a sleep timer that stops at the end of the chapter.

### 🌏 Stuck on a paragraph? Tap translate

- Learning Chinese or English? Tap the translate button and the paragraph you're on shows up in the other language, right at the top of the page.
- Tap again and it gets out of your way, and the reading picks up where it left off.
- The translator reads the paragraph before too, so names and forms of address stay consistent.

### 🌙 Made for reading in bed

- A quiet, smoky-glass dark theme. Warm grey text on near-black, so it doesn't glare at 1 a.m.
- English books are set in Literata, a typeface designed for long reads on screens.
- Text flows in the book's own paragraphs, never chopped mid-thought.

## Privacy

Everything happens on your phone: the voice, the translation, your library, your progress. No account, no analytics, no ads. The only time Baybook touches the internet is the one-time model download, and only over Wi-Fi.

## Will it run on my phone?

| | |
|---|---|
| Android | 12 or newer (switching the app's language needs 13) |
| Chip | 64-bit ARM with i8mm, which covers most flagships from the last couple of years (Snapdragon 8 Gen 1 and up, Dimensity 9000 and up) |
| Storage | About 2.2 GB for the models (voice 0.86 GB, translator 1.35 GB), plus up to 2 GB of cached audio |

On a phone that can't keep up, Baybook tells you up front instead of crashing, and you can still read normally.

## Getting started

1. Grab the latest `.apk` from [Releases](https://github.com/kyoro1123/baybook/releases/latest) and install it.
2. Open the app and tap **Download the voice model**. Stay on Wi-Fi; you can start reading while it downloads.
3. Tap **＋** to import an EPUB, then press play.

> Want automatic updates? Add this repo to [Obtainium](https://github.com/ImranR98/Obtainium).

<details>
<summary><b>Building from source</b></summary>

<br />

```bash
git clone --recursive https://github.com/kyoro1123/baybook.git
cd baybook
./gradlew assembleDebug          # the first build compiles the native engines: ~10 min
./gradlew testDebugUnitTest      # unit tests + UI screenshots (app/build/screenshots)
./gradlew lintDebug
```

You'll need JDK 21, the Android SDK, NDK `30.0.16248370`, CMake `4.1.2`, plus a host C++ compiler and Python (used to build the GPU shaders). Signing is optional: put `BAYBOOK_KEYSTORE` and `BAYBOOK_KEYSTORE_PASSWORD` in `local.properties`, or the debug key is used. Pushing a `v*` tag makes CI build and publish a signed release.

The internals (native layer, streaming synthesis, paragraph splitting) are written up in [`docs/design.md`](docs/design.md), in Chinese.

</details>

## Credits

- [Qwen3-TTS](https://github.com/QwenLM/Qwen3-TTS) by Alibaba Qwen and [qwentts.cpp](https://github.com/ServeurpersoCom/qwentts.cpp): the voice
- [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF) by Tencent Hunyuan and [llama.cpp](https://github.com/ggml-org/llama.cpp): the translator
- [Literata](https://github.com/googlefonts/literata): English body text, SIL Open Font License
- [Haze](https://github.com/chrisbanes/haze): the frosted glass

Models and fonts belong to their respective authors.
