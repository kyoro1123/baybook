<div align="center">

<img src="docs/images/icon.png" width="144" alt="Baybook 图标：一只大喊的边牧" />

# Baybook

**能读，也能听的电子书。一只边牧，在你手机里给你念书。**

<a href="https://github.com/kyoro1123/baybook/releases/latest"><img src="https://img.shields.io/badge/下载安卓版-A86420?style=for-the-badge" alt="下载安卓版" /></a>

免费开源 · Android 12 及以上 · [English](README.md)

<br />

<img src="docs/images/hero_zh.png" alt="Baybook 的书库、朗读与翻译" />

</div>

<br />

导入一本书，按下播放，它就开始念。声音是手机现场生成的，不用等整本书转换，也不用联网。想自己读的时候，按下暂停，它就是一本安静的电子书，位置还在刚才听到的地方。

<br />

<a href="https://www.youtube.com/watch?v=nF1pJ7_Wf4A"><img src="docs/images/film_zh.jpg" alt="观看 Baybook 宣传片（YouTube）" /></a>

<br />

<img src="docs/images/listen_zh.png" alt="声音读到哪，页面就跟到哪：朗读时当前段亮起" />

想听哪一段，就点哪一段。锁屏以后照常朗读，在耳机、锁屏和灵动岛上都能暂停，或者跳到下一段。

<br />

<img src="docs/images/translate_zh.png" alt="看不懂的一段，点一下「译文」：译文从播放栏里展开" />

读英文书看中文，读中文书看英文。看完再点一下收起，刚才在听的话，会接着念。

<br />

<img src="docs/images/voices_zh.png" alt="每本书，选一个声音：字号、语速、音色与定时" />

每本书都记得自己的声音。段落之间停约一秒，句子之间停约半秒，像真人一样换气。睡前设好定时，它会读完当前这一段再停。

<br />

<img src="docs/images/cards_zh.png" alt="每张封面都是闪卡：手指划过，彩虹箔面倾斜反光" />

不碰它，就是原来的封面。给书标一颗星，箔面会更华丽；七种颜色各代表什么，由你来定。

<br />

## 适合久读

夜里是近黑的底配暖灰的字，白天是纸色的底配深灰的字，跟着手机自动切换。英文用专为屏幕长读设计的 Literata，段落照原书的样子排。

目录、注释、版权页，还有网文里夹带的广告和求票，导入时就清掉了，看到和听到的都是正文。支持 EPUB、MOBI、AZW3 和 TXT。

书多了也好找。书库可以按书名排，中文和英文排在同一套 A–Z 里，手指沿着右边的字母一滑就到。

## 隐私

朗读和翻译都在你的手机上完成，书和阅读进度也只存在手机里。没有账号，没有统计，没有广告。

只有两件事需要联网：第一次下载模型，以及打开应用时看一眼 GitHub 上有没有新版本，一天最多一次。

## 开始使用

1. [下载最新版](https://github.com/kyoro1123/baybook/releases/latest)的 `.apk`，在手机上打开安装。
2. 打开应用，点「下载朗读模型」，选一个速度快的来源，国内一般是魔搭社区。模型有 1 GB 多，建议连着 Wi-Fi 下，下载时可以先看书。
3. 点右上角的 **＋** 导入书，一次可以选好几本，然后按下播放。

朗读和翻译需要近两三年的旗舰手机（骁龙 8 系、天玑 9000 系），两个模型一共约 2.5 GB，听过的声音最多再占 2 GB。跑不动模型的手机，仍然可以正常看书。

出了大版本，书库顶部会提示。新版直接覆盖安装，不要先卸载，书和进度都会保留。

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

朗读和翻译只支持 64 位 ARM，处理器要有 i8mm 指令。切换界面语言需要 Android 13。

原理和取舍见[设计文档](docs/design.md)，开发约定见 [`CLAUDE.md`](CLAUDE.md)。想收到每一个小版本，可以把仓库地址添加到 [Obtainium](https://github.com/ImranR98/Obtainium)。

</details>

## 致谢

Baybook 建立在这些作品之上：

- 朗读：Zyphra 的 [ZONOS3-Mini](https://huggingface.co/Zyphra/ZONOS3-Mini)，运行在 [ggml](https://github.com/ggml-org/ggml) 上；中文音色取自 [CSEMOTIONS](https://huggingface.co/datasets/ATH-MaaS/CSEMOTIONS) 数据集的录音
- 翻译：腾讯混元的 [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF)，运行在 [llama.cpp](https://github.com/ggml-org/llama.cpp) 上
- 英文字体：[Literata](https://github.com/googlefonts/literata)，SIL Open Font License
- 玻璃的折射：参考 Kyant 的 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，Apache License 2.0
- 闪卡封面：移植自 Simon Goellner 的 [pokemon-cards-css](https://github.com/simeydotme/pokemon-cards-css)，GPL-3.0
- MOBI 与 AZW3 的读取：移植自 [foliate-js](https://github.com/johnfactotum/foliate-js)，MIT 许可证

模型与字体的版权归各自作者所有。

Baybook 以 [GPL-3.0](LICENSE) 开源，可以自由使用、修改和分享；分发自己改过的版本时，也要以同样的许可证公开源码。
