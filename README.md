<div align="center">

<img src="docs/images/icon.png" width="128" alt="Baybook icon: a shouting border collie" />

# Baybook

**An e-book reader that also reads to you, entirely on your phone.**

**English** · [简体中文](README.zh-CN.md)

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#will-it-run-on-my-phone)
[![100% on-device](https://img.shields.io/badge/voice%20%26%20translation-100%25%20on--device-E5A55D)](#privacy)
[![English · 中文](https://img.shields.io/badge/UI-English%20·%20中文-D9D4CB)](#)
[![Build](https://github.com/kyoro1123/baybook/actions/workflows/android.yml/badge.svg)](https://github.com/kyoro1123/baybook/actions/workflows/android.yml)

[**Download the APK**](https://github.com/kyoro1123/baybook/releases/latest) · [How it works](docs/design.md)

<br />

<img src="docs/images/hero_en.png" alt="Library, listening and translation in Baybook" />

</div>

---

## Turn any ebook into an audiobook

Drop in an EPUB, MOBI, AZW3 or TXT file and hit play. Tables of contents, footnotes, copyright pages and the ads that pirate sites stamp into web novels are cleaned out on import, so you hear only the story. Baybook turns the text into speech right there on your phone, a paragraph at a time, as you listen. There's nothing to convert ahead of time and nothing to upload. Tap any paragraph and it starts reading from there.

### Reading and listening share one bookmark

<img src="docs/images/listen_en.png" alt="The paragraph being read is lit" />

- The paragraph being read lights up, and the page glides along with the voice.
- Touch the text and the voice waits for you. Let go and it picks up right where you stopped.
- Keeps going with the screen off. Play, pause or skip a paragraph from your lock screen, notification shade or headphones, with the book's cover on show.

### Natural voices

<img src="docs/images/voices_en.png" alt="Text size, speed, voices and the sleep timer, opened from the player" />

- Four Mandarin voices and four English ones, British and American.
- Each book keeps its own narrator, and you can preview a voice before you pick it.
- Change the speed from 0.75× to 1.5× without changing the pitch, or set a sleep timer: it lets the paragraph finish, or stops at the end of the chapter.
- Paced like a narrator: about a second between paragraphs, half a second between sentences.
- If the voice skips a phrase or gets stuck repeating one, Baybook catches it and reads that bit again.

### Translate the paragraph you're on

<img src="docs/images/translate_en.png" alt="The translation, opened from the player under the paragraph" />

- Learning Chinese or English? Tap **Translation** and the player opens up to show the paragraph you're on in the other language.
- Tap again and it gets out of your way, and the reading picks up where it left off.
- The translator reads the paragraph before too, so names and forms of address stay consistent.

### Easy on the eyes, day and night

- Quiet glass that takes its colour from the page behind it, in a dark and a light theme, following your phone unless you choose. Warm grey on near-black doesn't glare at 1 a.m.; dark ink on warm paper holds up in daylight.
- English books are set in Literata, a typeface designed for long reads on screens.
- Text follows the book's own paragraphs.
- Chapters come from the book's own table of contents. Tap the title to see them all, or search for one by name.

### A shelf of foil cards

<img src="docs/images/cards_en.png" alt="A cover tilting under a finger, its rainbow foil catching the light" />

- Every cover is a holographic card: slide a finger sideways across it and it tilts and catches the light. Leave it alone and it's just the cover.
- Give a book one of seven coloured stars for a bolder foil, each star with its own. What the colours mean is up to you.
- Tap a star at the top of the library to see only those books, or search by title or author.

## Privacy

Everything happens on your phone: the voice, the translation, your library, your progress. No account, no analytics, no ads. Baybook goes online for two things only: the one-time model download, and a look at GitHub for a new version when you open the app (at most once a day, sending nothing about you).

## Will it run on my phone?

| | |
|---|---|
| Android | 12 or newer (switching the app's language needs 13) |
| Chip | 64-bit ARM with i8mm, which covers most flagships from the last couple of years (Snapdragon 8 Gen 1 and up, Dimensity 9000 and up) |
| Storage | About 2.5 GB for the models (voice 1.12 GB, translator 1.35 GB), plus up to 2 GB of cached audio |

On a phone that can't keep up, Baybook tells you up front instead of crashing, and you can still read normally.

## Getting started

1. Grab the latest `.apk` from [Releases](https://github.com/kyoro1123/baybook/releases/latest) and install it.
2. Open the app and tap **Download the voice model**. Pick a source from the list; each one shows its speed (in mainland China that is usually ModelScope). It works over mobile data too, so Wi-Fi is kinder to your plan. You can start reading while it downloads.
3. Tap **＋** to import an EPUB, MOBI, AZW3 or TXT file, then press play.

When a major version comes out, a note at the top of your library takes you to Settings to download it; then open it from your phone's Download folder. Install it over the old one without uninstalling first, and your books and progress stay.

> Small fixes are not announced, but Settings always offers the latest one. To hear about every version, add this repo to [Obtainium](https://github.com/ImranR98/Obtainium).

<details>
<summary><b>Building from source</b></summary>

<br />

```bash
git clone https://github.com/kyoro1123/baybook.git
cd baybook
git submodule update --init --depth 1
git -C third_party/zonos3 submodule update --init --depth 1 servers/ggml/ggml third_party/zyphra-textnorm
./gradlew assembleDebug          # the first build compiles the native engines: ~10 min
./gradlew testDebugUnitTest      # unit tests + UI screenshots (app/build/screenshots)
./gradlew lintDebug
```

You'll need JDK 21, the Android SDK, NDK `30.0.16248370`, CMake `4.1.2`, Python (the native build's configure step uses it) and [rustup](https://rustup.rs) (the number reader is Rust; `app/src/main/cpp/rust-toolchain.toml` pins the version and rustup fetches it). Signing is optional: put `BAYBOOK_KEYSTORE` and `BAYBOOK_KEYSTORE_PASSWORD` in `local.properties`, or the debug key is used. Pushing a `v*` tag makes CI build and publish a signed release.

The internals (native layer, streaming synthesis, paragraph splitting) are written up in [`docs/design.md`](docs/design.md), in Chinese.

</details>

## Credits

- [ZONOS3-Mini](https://huggingface.co/Zyphra/ZONOS3-Mini) by Zyphra, run on its own C++ runtime and [ggml](https://github.com/ggml-org/ggml): the voice. The Chinese voices come from recordings in [CSEMOTIONS](https://huggingface.co/datasets/ATH-MaaS/CSEMOTIONS)
- [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF) by Tencent Hunyuan and [llama.cpp](https://github.com/ggml-org/llama.cpp): the translator
- [Literata](https://github.com/googlefonts/literata): English body text, SIL Open Font License
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant: the lens in the glass follows its shader, Apache License 2.0
- [foliate-js](https://github.com/johnfactotum/foliate-js): the MOBI and AZW3 reader is ported from its decoder, MIT License
- [pokemon-cards-css](https://github.com/simeydotme/pokemon-cards-css) by Simon Goellner: the holographic cover is ported from it, GPL-3.0

Models and fonts belong to their respective authors.

## License

Baybook is free software under the [GNU General Public License v3.0](LICENSE). Use it, change it and share it; if you pass on a version of your own, its source has to be open under the same licence.
