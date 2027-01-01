<div align="center">

<img src="docs/images/icon.png" width="144" alt="Baybook 图标：一只大喊的边牧" />

# Baybook

**能读，也能听的电子书。朗读和翻译都在手机上完成。**

<a href="https://github.com/kyoro1123/baybook/releases/latest"><img src="https://img.shields.io/badge/下载安卓版-A86420?style=for-the-badge" alt="下载安卓版" width="114" /></a>

免费开源 · Android 12 及以上 · [English](README.md)

<br />

<img src="docs/images/hero_zh.png" alt="Baybook 的书库、朗读与翻译" />

<br />
<br />

打开一本书，按下播放，Baybook 就开始朗读。声音由手机实时生成，不用先转换整本书，也不用联网。按下暂停，它就是一本安静的电子书，停在刚听到的那一段。

<br />

<a href="https://www.youtube.com/watch?v=nF1pJ7_Wf4A"><img src="docs/images/film_zh.jpg" alt="观看 Baybook 宣传片（YouTube）" /></a>

<br />
<br />

<img src="docs/images/listen_zh.png" alt="声音读到哪，页面就跟到哪：朗读时当前段亮起" />

点哪一段，就从哪一段读起。锁屏后照常朗读，在耳机、锁屏和灵动岛上都能暂停，或者跳到下一段。

<br />

<img src="docs/images/saved_zh.png" alt="出门前，先存好几章：章节列表里，有的已存好，有的正在存" />

存好的章节会一直留着，直到你删掉它。<br />一小时的声音约占 29 MB。

<br />

<img src="docs/images/translate_zh.png" alt="看不懂的一段，点「译文」：译文从播放栏里展开" />

看译文时，朗读会停下来等你。<br />收起译文，从这一段的开头接着读。

<br />

<img src="docs/images/voices_zh.png" alt="每本书，选一个声音：中英文各四种音色，可以试听" />

语速从 0.75 倍到 2 倍，变速不变调。<br />睡前设好定时，它会读完当前这一段再停。

<br />

<img src="docs/images/cards_zh.png" alt="每张封面都是闪卡：手指划过，彩虹箔面倾斜反光" />

不碰它，就是原来的封面。<br />七种颜色各代表什么，由你来定。

<br />

</div>

## 适合久读

深色是石板蓝的底配雪白的字，浅色是羊皮纸色的底配棕墨色的字，跟随手机自动切换。英文用专为屏幕长读设计的 Literata，段落照原书的样子排。

目录、注释、版权页，还有网文里夹带的广告和求票，导入时就清掉了，看到和听到的都是正文。支持 EPUB、MOBI、AZW3 和 TXT。

书多了也好找。书库可以按书名排，中文和英文排在同一套 A–Z 里，手指沿着右边的字母一滑就到。

## 隐私

没有账号，没有统计，没有广告。书和阅读进度只存在手机里，除非你开着安卓自带的云备份。

需要联网的只有两件事：下载模型和新版本，以及打开应用时看一眼 GitHub 上有没有更新，一天最多一次。

## 开始使用

1. [下载最新版](https://github.com/kyoro1123/baybook/releases/latest)的 `.apk`，在手机上打开安装。
2. 打开应用，点「下载朗读模型」，选一个速度快的来源，国内一般是魔搭社区。模型有 1 GB 多，建议连着 Wi-Fi 下，下载时可以先看书。
3. 点右上角的 **＋** 导入书，一次可以选好几本，然后按下播放。

更新时直接覆盖安装，不要先卸载，书和进度都会保留。出了大版本，书库顶部会提示。

## 手机要求

朗读和翻译需要近几年的旗舰手机：骁龙 8 Gen 1、天玑 9000，或者更新的型号。跑不动模型的手机，仍然可以正常看书。

骁龙 8 Gen 2 及以上还支持 NPU 加速，更快，也更省电。我们在第五代骁龙 8 至尊版上以 1.25 倍速连续听了半小时，开着 NPU 时，耗电约为不开的一半。

两个模型一共约 2.5 GB，听过的声音最多再占 500 MB，自己缓存的章节另算。

## 后续更新

Baybook 想做的都已经做完，不再加新功能。往后只修 bug，朗读和翻译模型出了新版就跟着换。

遇到问题，欢迎[告诉我们](https://github.com/kyoro1123/baybook/issues)，或者直接提交修改。想要它没有的功能，可以把代码拿去改成你自己的，从哪里下手写在下面。

<br />

<details>
<summary><b>给开发者</b></summary>

<br />

```bash
git clone https://github.com/kyoro1123/baybook.git
cd baybook
git submodule update --init --depth 1
git -C third_party/zonos3 submodule update --init --depth 1 servers/ggml/ggml third_party/zyphra-textnorm
./gradlew assembleDebug          # 首次含原生编译，约 10 分钟
./gradlew testDebugUnitTest      # 单元测试 + 界面截图（app/build/screenshots）
./gradlew lintDebug
```

需要 JDK 21、Android SDK、NDK `30.0.16248370`、CMake `4.1.2`、Python 和 [rustup](https://rustup.rs)（Rust 版本由 `app/src/main/cpp/rust-toolchain.toml` 锁定，会自动下载）。签名可选：在 `local.properties` 写 `BAYBOOK_KEYSTORE` 与 `BAYBOOK_KEYSTORE_PASSWORD`，没有就用调试签名。推送 `v*` 标签时，CI 会构建并发布签名的 APK。

要带上 NPU 加速，还需要高通的 [Hexagon SDK](https://github.com/snapdragon-toolchain/hexagon-sdk/releases) 6.7.0.0，在 `local.properties` 里用 `HEXAGON_SDK_ROOT` 指过去。没有它也能编译，只是全部用 CPU 算。

**改成你自己的。** Kotlin 代码在 `app/src/main/java/app/baybook`，原生代码在 `app/src/main/cpp`。

| 想改什么 | 从哪里下手 |
|---|---|
| 朗读模型 | `data/model/ModelStore.kt` 和 `ModelSource.kt` 写着下载哪些文件、从哪里下，`tts_jni.cpp` 负责运行。换完提升 `data/speech/SpeechText.kt` 里的 `ENGINE_VERSION`，不然放的还是缓存里的旧声音。 |
| 翻译模型 | 同样先改那两个文件，再改 `data/translation/Translator.kt`（提示词）和 `mt_jni.cpp`（运行）。换完提升 `Translator.kt` 里的 `MODEL_VERSION`。 |
| 音色 | 把 ZONOS3 的声纹文件（`.npy`）放进 `assets/voices`，再在 `domain/model/Voice.kt`、`ui/voice/VoicePicker.kt` 和两份 `strings.xml` 里各加一项。 |
| 书的清洗规则 | `domain/book` 和 `data/book`。改完提升 `TextPipeline.VERSION`，书库里已有的书会重新整理。 |
| 颜色、字体、玻璃 | `ui/theme` 和 `ui/design` |

要发布自己的版本，先换掉名字、图标和 `applicationId`，再把 `data/update/UpdateStore.kt` 里的 `HOME` 改成你的仓库地址，否则它会提示读者来装我们的更新。

朗读和翻译只支持 64 位 ARM，处理器要有 i8mm 指令。切换界面语言需要 Android 13。

原理和取舍见[设计文档](docs/design.md)，开发约定见 [`CLAUDE.md`](CLAUDE.md)。想收到每一个小版本，可以把仓库地址添加到 [Obtainium](https://github.com/ImranR98/Obtainium)。

</details>

## 致谢

Baybook 建立在这些作品之上：

- 朗读：Zyphra 的 [ZONOS3-Mini](https://huggingface.co/Zyphra/ZONOS3-Mini)，运行在 [ggml](https://github.com/ggml-org/ggml) 上；中文音色取自 [CSEMOTIONS](https://huggingface.co/datasets/ATH-MaaS/CSEMOTIONS) 数据集的录音
- 翻译：腾讯混元的 [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF)，运行在 [llama.cpp](https://github.com/ggml-org/llama.cpp) 上
- 英文字体：[Literata](https://github.com/googlefonts/literata)，SIL Open Font License
- 图标：[Lucide](https://lucide.dev)，ISC 许可证
- 玻璃的折射：参考 Kyant 的 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，Apache License 2.0
- 闪卡封面：移植自 Simon Goellner 的 [pokemon-cards-css](https://github.com/simeydotme/pokemon-cards-css)，GPL-3.0
- MOBI 与 AZW3 的读取：移植自 [foliate-js](https://github.com/johnfactotum/foliate-js)，MIT 许可证

模型与字体的版权归各自作者所有。

Baybook 以 [GPL-3.0](LICENSE) 开源，可以自由使用、修改和分享；分发自己改过的版本时，也要以同样的许可证公开源码。
