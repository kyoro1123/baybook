<div align="center">

<img src="docs/images/icon.png" width="144" alt="Baybook icon: a shouting border collie" />

# Baybook

**An e-book reader that also reads to you, entirely on your phone.**

<a href="https://github.com/kyoro1123/baybook/releases/latest"><img src="https://img.shields.io/badge/Download_for_Android-A86420?style=for-the-badge" alt="Download for Android" width="286" /></a>

Free and open source · Android 12 or newer · [简体中文](README.zh-CN.md)

<br />

<img src="docs/images/hero_en.png" alt="Library, listening and translation in Baybook" />

<br />
<br />

Open a book, press play, and Baybook reads it aloud. Your phone makes the voice as you listen, so there is no converting the book first and no connection needed. Press pause and it's a quiet e-book again, open at the paragraph you just heard.

<br />

<a href="https://www.youtube.com/watch?v=e9fzf8B63b8"><img src="docs/images/film_en.jpg" alt="Watch the Baybook film on YouTube" /></a>

<br />
<br />

<img src="docs/images/listen_en.png" alt="The page follows the voice: the paragraph being read is lit" />

Tap any paragraph to hear it from there. The voice keeps going with the screen off, and you can pause or skip ahead from your headphones or the lock screen.

<br />

<img src="docs/images/saved_en.png" alt="Save a few chapters before you go: some are saved, one is being made" />

Saved chapters stay until you delete them.<br />An hour of speech takes about 29 MB.

<br />

<img src="docs/images/translate_en.png" alt="Stuck on a paragraph? The translation opens from the player" />

The voice waits while you read the translation.<br />Put it away, and the paragraph is read again from the start.

<br />

<img src="docs/images/voices_en.png" alt="A narrator for every book: four English voices, each with a preview" />

Listen at 0.75× to 2× without the pitch changing.<br />Set the sleep timer, and it finishes the paragraph before it stops.

<br />

<img src="docs/images/cards_en.png" alt="Every cover is a foil card: tilting under a finger, rainbow foil catching the light" />

Leave a cover alone and it's just the cover.<br />What the seven colours mean is up to you.

<br />

</div>

## Made for long reads

Snow white on slate blue at night, brown ink on parchment by day, switching along with your phone. English books are set in Literata, a typeface designed for reading on screens, and paragraphs follow the book's own.

Tables of contents, footnotes, copyright pages and the ads stamped into web novels are cleared out when you import a book, so what you see and hear is the text itself. Baybook opens EPUB, MOBI, AZW3 and TXT.

A big library stays easy to get around. Sort it by title and run a finger down the A–Z at the edge; Chinese titles are filed there too, by their pinyin.

## Privacy

No account, no analytics, no ads. Your books and progress stay on your phone; the only copy is Android's own backup, if you have it switched on.

Baybook goes online for two things: downloading its models and new versions, and checking GitHub for an update when you open it, at most once a day.

## Getting started

1. [Download the latest `.apk`](https://github.com/kyoro1123/baybook/releases/latest) and open it on your phone to install.
2. In the app, tap **Download the voice model** and pick whichever source is fastest. It's a little over 1 GB, so Wi-Fi is a good idea. You can read while it downloads.
3. Tap **＋** to add your books, as many at once as you like, then open one and press play.

To update, install the new version over the old one without uninstalling first, and your books and progress stay. When a major version comes out, the library tells you.

## What you need

The voice and the translator need a flagship phone from the last few years: Snapdragon 8 Gen 1, Dimensity 9000, or newer. On a phone that can't run them, Baybook is still a perfectly good reader.

With a Snapdragon 8 Gen 2 or newer, Baybook can also use the NPU, which is quicker and easier on the battery. In our test on a Snapdragon 8 Elite Gen 5, half an hour of listening at 1.25× took about half the power with it on.

The two models take about 2.5 GB. Audio you've listened to is kept in up to 500 MB more, and chapters you save yourself come on top of that.

## Feature complete

Baybook does what it set out to do, and no new features are planned. From here on it gets bug fixes, and new voice and translation models as their makers release them.

Found a bug? [Open an issue](https://github.com/kyoro1123/baybook/issues), or send a fix. Want something it doesn't do? Take the code and make it yours; the notes below show where to start.

<br />

<details>
<summary><b>For developers</b></summary>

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

You'll need JDK 21, the Android SDK, NDK `30.0.16248370`, CMake `4.1.2`, Python and [rustup](https://rustup.rs), which fetches the Rust version pinned in `app/src/main/cpp/rust-toolchain.toml`. Signing is optional: put `BAYBOOK_KEYSTORE` and `BAYBOOK_KEYSTORE_PASSWORD` in `local.properties`, or the debug key is used. Pushing a `v*` tag makes CI build and publish a signed release.

NPU support also needs Qualcomm's [Hexagon SDK](https://github.com/snapdragon-toolchain/hexagon-sdk/releases) 6.7.0.0, with `HEXAGON_SDK_ROOT` in `local.properties` pointing at it. Without it you get a build that runs on the CPU alone.

**Making it your own.** Kotlin paths are under `app/src/main/java/app/baybook`, native ones under `app/src/main/cpp`.

| To change | Start with |
|---|---|
| The voice model | `data/model/ModelStore.kt` and `ModelSource.kt` for the files and where they come from, `tts_jni.cpp` for running it. Raise `ENGINE_VERSION` in `data/speech/SpeechText.kt`, or old audio keeps playing from the cache. |
| The translation model | The same two model files, then `data/translation/Translator.kt` for the prompt and `mt_jni.cpp` for running it. Raise `MODEL_VERSION` in `Translator.kt`. |
| The voices | Put a ZONOS3 speaker embedding (`.npy`) in `assets/voices`, then add it to `domain/model/Voice.kt`, `ui/voice/VoicePicker.kt` and both `strings.xml` files. |
| How books are cleaned up | `domain/book` and `data/book`. Raise `TextPipeline.VERSION`, and books already on the shelf are processed again. |
| Colours, type and glass | `ui/theme` and `ui/design` |

Before you publish a version of your own, give it its own name, icon and `applicationId`, and point `HOME` in `data/update/UpdateStore.kt` at your repository. Otherwise it will offer your readers our updates.

The voice and the translator run on 64-bit ARM chips with i8mm. Switching the app's language needs Android 13.

How it all works is written up in [`docs/design.md`](docs/design.md), in Chinese. To hear about every small release, add this repo to [Obtainium](https://github.com/ImranR98/Obtainium).

</details>

## Credits

Baybook is built on the work of others:

- The voice: [ZONOS3-Mini](https://huggingface.co/Zyphra/ZONOS3-Mini) by Zyphra, running on [ggml](https://github.com/ggml-org/ggml), with Chinese voices from recordings in [CSEMOTIONS](https://huggingface.co/datasets/ATH-MaaS/CSEMOTIONS)
- The translator: [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF) by Tencent Hunyuan, running on [llama.cpp](https://github.com/ggml-org/llama.cpp)
- The English typeface: [Literata](https://github.com/googlefonts/literata), SIL Open Font License
- The icons: [Lucide](https://lucide.dev), ISC License
- The lens in the glass: after [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant, Apache License 2.0
- The foil covers: ported from [pokemon-cards-css](https://github.com/simeydotme/pokemon-cards-css) by Simon Goellner, GPL-3.0
- MOBI and AZW3 support: ported from [foliate-js](https://github.com/johnfactotum/foliate-js), MIT License

Models and fonts belong to their respective authors.

Baybook is free software under the [GPL-3.0](LICENSE). Use it, change it and share it; if you pass on a version of your own, its source has to be open under the same licence.
