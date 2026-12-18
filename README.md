# Baybook

一只比格陪你读书：安卓 EPUB 阅读器，像音乐播放器一样既能读也能听。

*An Android EPUB reader you can read or listen to — speech and translation run entirely on the phone.*

- **实时朗读**：Qwen3-TTS 在手机上边生成边播放，不联网、不需要服务器；当前句高亮，页面跟着声音走。
- **读听同一个位置**：拖滚轮或进度条即接管位置，松手从那里接着读；锁屏、耳机照常控制。
- **点「译」学英语 / 中文**：Hy-MT 在手机上翻译当前段（中英互译）。
- 安静的黑色磨砂玻璃界面；界面中英双语。

## 要求

- Android 12+、arm64（界面语言切换需 Android 13+），CPU 支持 i8mm / dotprod（近两三年的骁龙、天玑旗舰）。
- 首次使用下载约 2.2 GB 模型（仅 Wi-Fi）。

## 构建

```bash
git submodule update --init --recursive
./gradlew assembleDebug          # 首次含原生编译，约 10 分钟
./gradlew testDebugUnitTest      # 单测 + 截图渲染（app/build/screenshots）
./gradlew lintDebug
```

需要 JDK 21、Android SDK、NDK `30.0.16248370`、CMake `4.1.2`，以及一个本机 C++ 编译器和 Python（编译 ggml 着色器时用）。签名可选：在 `local.properties` 写 `BAYBOOK_KEYSTORE` / `BAYBOOK_KEYSTORE_PASSWORD`，没有就用调试签名。

推送 `v*` 标签时 CI 会发布签名的 release APK。

## 文档

- [`docs/design.md`](docs/design.md)：做什么、怎么做
- [`CLAUDE.md`](CLAUDE.md)：开发约定与视觉规范

## 许可

Literata 字体使用 SIL Open Font License（见 `app/src/main/assets/licenses`）。模型版权归各自作者：Qwen3-TTS（阿里通义）、Hy-MT（腾讯混元）。
