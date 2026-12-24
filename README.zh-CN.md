<div align="center">

<img src="docs/images/icon.png" width="128" alt="Baybook 图标：一只大喊的边牧" />

# Baybook

**能读，也能听的电子书。一只边牧，在你手机里给你念书。**

[English](README.md) · **简体中文**

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#适用设备)
[![离线](https://img.shields.io/badge/朗读与翻译-完全离线-E5A55D)](#隐私)
[![中文 · English](https://img.shields.io/badge/界面-中文%20·%20English-D9D4CB)](#)
[![Build](https://github.com/kyoro1123/baybook/actions/workflows/android.yml/badge.svg)](https://github.com/kyoro1123/baybook/actions/workflows/android.yml)

[**下载 APK**](https://github.com/kyoro1123/baybook/releases/latest) · [设计文档](docs/design.md)

<br />

<img src="docs/images/hero_zh.png" alt="Baybook 的书库、朗读与翻译" />

</div>

---

## 像听歌一样听书

导入一本 EPUB、MOBI、AZW3 或 TXT，按下播放。目录、注释、版权页，还有网文里夹带的广告和求票，导入时就清掉了，听到的只有正文。Baybook 用手机上的 **ZONOS3-Mini** 模型现场生成朗读：不用提前转换整本书，不用联网，也不用服务器。点哪一段，就从哪一段读起。

### 读与听，永远在同一个位置

<img src="docs/images/listen_zh.png" alt="朗读时当前段亮起" />

- 朗读时当前段亮起，页面跟着声音平滑地翻到下一段。
- 手指一碰滚轮，声音就停下来等你；松手，从你停下的地方接着读。
- 锁屏、熄屏照常朗读；锁屏、通知栏、耳机上可以播放、暂停、跳到上一段或下一段，灵动岛和锁屏上显示书的封面。

### 八种声音，配合书的语言

<img src="docs/images/voices_zh.png" alt="从播放栏展开的字号、语速、音色与定时" />

- 中文四种（普通话），英文四种（英式、美式口音）。
- 每本书各自选音色，选之前可以先试听。
- 语速 0.75× 到 1.5×，变速不变调；可以定时，到时间后读完当前一段再停，也可以本章读完就停。
- 像真人朗读一样换气：段与段之间停约 1 秒，句与句之间约半秒。
- 模型偶尔漏念一句或卡住重复时，会自己发现并把那一处重新念一遍。

### 点「译文」，中英对照

<img src="docs/images/translate_zh.png" alt="从播放栏展开的当前段译文" />

- 读到一段看不懂，点一下「译文」：朗读暂停，译文从播放栏里展开。
- 再点一下，译文收起，接着往下读。
- 翻译由手机上的 **混元 Hy-MT** 完成，会参考上一段，人名、称呼前后一致。

### 白天夜里都不刺眼

- 安静的玻璃界面：玻璃没有自己的颜色，透出背后的页面；深色浅色都有，默认跟随手机。夜里是近黑底配暖灰字，白天是暖纸色配深灰字，久读不累眼。
- 中文用黑体，英文正文用专为屏幕长读设计的 Literata。
- 段落按原书的自然段排列，不会切成半句。
- 章节照原书的目录来。点一下书名就能看到全部章节，也可以按章名查找。

### 书架上全是闪卡

<img src="docs/images/cards_zh.png" alt="手指划过封面，彩虹箔面倾斜反光" />

- 每本书的封面都是一张闪卡，手指横着划过会倾斜、反光；不碰它，就是原来的封面。
- 给书标一颗星，箔面更华丽。七种颜色各有一种箔面，颜色代表什么由你来定。
- 点一下书库顶部的星星，就只看这种颜色的书；也可以按书名或作者查找。

## 隐私

朗读和翻译都在你的手机上完成。书、进度、声音缓存都只存在本机，没有账号，没有统计，没有广告。联网只有两件事：第一次下载模型，和打开应用时去 GitHub 看一眼有没有新版本（一天最多一次，不发送任何个人信息）。

## 适用设备

| | |
|---|---|
| 系统 | Android 12 及以上（界面语言切换需要 Android 13） |
| 处理器 | 64 位 ARM，支持 i8mm 指令：近两三年的骁龙 8 系、天玑 9000 系旗舰 |
| 空间 | 模型约 2.5 GB（朗读 1.12 GB + 翻译 1.35 GB），声音缓存最多 2 GB |

不支持的手机会直接提示「这台手机不支持朗读和翻译」，仍然可以正常看书。

## 安装

1. 在 [Releases](https://github.com/kyoro1123/baybook/releases/latest) 下载最新的 `.apk`，在手机上打开安装。
2. 第一次打开时点「下载朗读模型」。在弹出的列表里选一个速度快的来源，国内一般选魔搭社区，不用翻墙。用流量也能下，但模型有 1 GB 多，建议连 Wi-Fi。下载期间可以先看书。
3. 点右上角的 **＋** 导入 EPUB、MOBI、AZW3 或 TXT，开始听吧。

有大版本更新时，书库顶部会提示，在设置里下载，再到手机的「下载」文件夹里点开安装。直接覆盖安装，不要先卸载，书和进度都会保留。

> 小修小补的版本不会在书库提示，但在设置里能下载。想每个版本都收到，把这个仓库的地址添加到 [Obtainium](https://github.com/ImranR98/Obtainium)。

<details>
<summary><b>从源码构建</b></summary>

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

需要 JDK 21、Android SDK、NDK `30.0.16248370`、CMake `4.1.2`、Python（原生库配置时用）和 [rustup](https://rustup.rs)（数字读法是 Rust 写的；版本由 `app/src/main/cpp/rust-toolchain.toml` 锁定，rustup 自动取）。签名可选：在 `local.properties` 写 `BAYBOOK_KEYSTORE` 与 `BAYBOOK_KEYSTORE_PASSWORD`，没有就用调试签名。推送 `v*` 标签时，CI 会构建并发布签名的 APK。

技术细节（原生层、实时合成、分段算法）见 [`docs/design.md`](docs/design.md)；开发约定见 [`CLAUDE.md`](CLAUDE.md)。

</details>

## 致谢

- [ZONOS3-Mini](https://huggingface.co/Zyphra/ZONOS3-Mini)（Zyphra，用它自己的 C++ 运行时与 [ggml](https://github.com/ggml-org/ggml)）：朗读。中文音色取自 [CSEMOTIONS](https://huggingface.co/datasets/ATH-MaaS/CSEMOTIONS) 数据集的录音
- [Hy-MT](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF)（腾讯混元）与 [llama.cpp](https://github.com/ggml-org/llama.cpp)：翻译
- [Literata](https://github.com/googlefonts/literata)：英文正文字体，SIL Open Font License
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Kyant）：玻璃的折射参考了它的着色器，Apache License 2.0
- [foliate-js](https://github.com/johnfactotum/foliate-js)：MOBI / AZW3 的读取移植自它的解码器，MIT 许可证
- [pokemon-cards-css](https://github.com/simeydotme/pokemon-cards-css)（Simon Goellner）：闪卡封面移植自它，GPL-3.0

模型与字体的版权归各自作者所有。

## 许可证

Baybook 以 [GNU 通用公共许可证第 3 版（GPL-3.0）](LICENSE)开源，可以自由使用、修改和分发；分发自己改过的版本时，也要以同样的许可证公开源码。
