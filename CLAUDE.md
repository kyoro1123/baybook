# Readio

安卓 EPUB 有声书阅读器：用克隆音色（局域网 GPT-SoVITS 服务器）或系统 TTS 朗读，逐句高亮的分段滚轮让文字跟着声音走。

- 需求：`docs/readio-2.0.html`（做什么）· 实现设计：`docs/implementation.html`（怎么做）
- 后端（readio-tts）不在本仓库；协议见 `data/tts/SynthesisApi.kt` 与其测试。

## 工作方式

用户**不看代码**，只在手机上验收。因此：

- 每次交付用中文、非技术语言说明改了什么、在手机上怎么验收（点哪里、应该看到什么）。
- 「完成」的定义：编译通过 + `testDebugUnitTest` 全绿 + `lintDebug` 0 error；改了界面就看一遍截图（见下）。能装机就装到手机上。
- 提交信息用中文 conventional 风格（`feat(reader): …`、`fix(queue): …`），与历史一致。代码注释用英文，写「为什么」。
- 只在用户要求时 push；不要提交 `local.properties`、keystore。

## 环境（Windows，无 Android Studio）

- JDK 21：`C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot`（`JAVA_HOME`）
- Android SDK（命令行版）：`C:\Android\sdk`（`ANDROID_HOME`），adb 在 `platform-tools`
- 签名：`C:\Android\keys\readio.jks`，路径与密码在 `local.properties`（debug/release 同一把钥匙，CI 用 secrets）
- 国内网络：Google/Maven Central 直连不通。`~/.gradle/init.d/cn-mirrors.init.gradle.kts` 把依赖指向阿里云镜像（仅本机）；Robolectric 运行时下载走 `local.properties` 的 `ROBOLECTRIC_REPO`。
- GitHub：本机 Clash 是 TUN 模式，GitHub 时通时断；git/gh 失败先重试。gh 在 `C:\Program Files\GitHub CLI\gh.exe`。
- 若 shell 里没有 `JAVA_HOME`/`ANDROID_HOME`，命令前先 `export JAVA_HOME="C:/Program Files/Microsoft/jdk-21.0.13.103-hotspot" ANDROID_HOME="C:/Android/sdk"`。

## 命令

```bash
./gradlew assembleDebug                 # APK → app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
./gradlew testDebugUnitTest             # 单测 + 截图渲染（约 1 分钟）
./gradlew testDebugUnitTest --tests "*ScreenshotTest*"   # 只渲染截图 → app/build/screenshots/*.png
./gradlew lintDebug                     # 报告 → app/build/reports/lint-results-debug.html
./gradlew assembleRelease               # R8 + 签名
```

装到手机（无线调试，手机与电脑同一 Wi-Fi；配对一次即可，端口每次开关无线调试会变）：

```bash
adb pair <IP>:<配对端口> <六位码>        # 仅首次
adb connect <IP>:<端口>
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
adb logcat -v time *:W | grep -i readio   # 崩溃与告警
adb exec-out screencap -p > shot.png      # 看手机当前屏幕
```

## 截图自查

`app/src/test/.../ui/ScreenshotTest.kt` 用 Robolectric 在 JVM 上渲染界面写成 PNG，改界面后用 Read 打开看。毛玻璃在 JVM 上无法模糊，显示为降级的半透明色；布局、字号、颜色是真实的。新增界面时：把 Screen 拆成「接 ViewModel 的外壳」+「只吃状态的 Content」，在测试里给 Content 喂假数据。

## 架构要点

- 能在 JVM 上验证的逻辑就写成纯函数：`domain/text`（分句/分组）、`domain/reader/ReaderMachine`（阅读器状态机）、`data/epub/EpubPaths`。改它们先改测试。
- 句子是唯一的位置单位（进度、音频、高亮都按句索引）。改分句/清洗规则必须同步提升 `TextPipeline.VERSION`，否则已导入的书高亮会漂移。
- **Room 用的是 `fallbackToDestructiveMigration`：数据库 version 一变，用户的书库和进度全部清空。** 改表结构前先问用户，或写 Migration。
- 翻译：`SmartTranslator` 路由在线（`LlmTranslationEngine`，OpenAI 兼容协议：DeepSeek/硅基流动/通义/自定义）与设备内（ML Kit），失败回落、会话缓存。
- 错误：抛 `ReadioException(code, detail)`；用户看到的文案只来自 `ui/error/ErrorText.kt`，从不显示异常原文。

## 视觉（单一主题：黑色磨砂玻璃，苹果设计语言）

- 颜色只用 `ui/theme/Palette`（iOS 深色系统色）；强调色 `Palette.Accent` 只给可点的东西。
- 组件在 `ui/design/`：`GlassScaffold`（环境光 + 浮动栏）、`GlassTopBar`、`GlassIconButton`、`Section`/`ListRow`/`RowDivider`（分组列表）、`SegmentedControl`、`Stepper`、`PillButton`、`GlassSheet`、`GlassAlert`、`FeedbackOverlay`、`CoverArt`。不要直接用 Material 的 Scaffold/TopAppBar/AlertDialog/Card。
- 真模糊（Haze `glass()`）只用于浮在内容上的东西；随内容滚动的卡片用 `card()`（半透明填充），省 GPU。
- 选中用对勾，状态用形状区分（不只靠颜色），点击反馈用 `pressable()`（缩放+变暗，无水波纹）。
