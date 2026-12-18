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

工具全部用 Scoop 装在用户目录，版本已 `scoop hold` 锁定；清单在 `~/scoopfile.json`（换机 `scoop import`）。

- JDK 21：Scoop `java/temurin21-jdk`（`JAVA_HOME` = `~\scoop\apps\temurin21-jdk\current`）
- Android SDK（命令行版，无 Android Studio）：Scoop `main/android-clt`（`ANDROID_HOME` = `~\scoop\apps\android-clt\current`），adb、sdkmanager 已在 PATH
- 签名：`~\.android\readio.jks`，备份在 `OneDrive\Backups\readio\`；路径与密码在 `local.properties`（路径里的 `:` 要写成 `\:`，否则 lint 报错）。debug/release 同一把钥匙，CI 用 secrets `READIO_KEYSTORE_B64` / `READIO_KEYSTORE_PASSWORD`
- GitHub：gh 已登录；网络偶尔连不上 GitHub 附件存储（下载 Actions artifact 会超时），失败先重试。
- 若 shell 里没有 `JAVA_HOME`/`ANDROID_HOME`（刚装完、终端没重开），从用户环境变量读：PowerShell 里 `$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME","User")`，`ANDROID_HOME`、`Path` 同理。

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
- 阅读页交互：点一句从那句读起；没有上一章/下一章按钮（换章走标题下拉的章节列表）；每章各记进度，书库显示整本书百分比（按句数算）。分段固定约 100 字，不是设置项。音色、语速、定时都在播放栏右侧的「朗读」面板；书籍详情只管语言、存储、删除。译文卡在顶栏下方。
- 系统朗读：`SystemTts` 的完成回调必须核对 utteranceId——换章时引擎还在收尾上一句，串号会让后面整串句子变成 0 字节文件，播放器报「格式无法识别」。
- 句子是唯一的位置单位（进度、音频、高亮都按句索引）。改分句/清洗规则必须同步提升 `TextPipeline.VERSION`，否则已导入的书高亮会漂移。
- **Room 用的是 `fallbackToDestructiveMigration`：数据库 version 一变，用户的书库和进度全部清空。** 改表结构前先问用户，或写 Migration。
- 翻译：`SmartTranslator` 路由在线（`LlmTranslationEngine`，OpenAI 兼容协议：DeepSeek/硅基流动/通义/自定义）与设备内（ML Kit），失败回落、会话缓存。
- 错误：抛 `ReadioException(code, detail)`；用户看到的文案只来自 `ui/error/ErrorText.kt`，从不显示异常原文。

## 视觉（单一主题：黑色烟熏磨砂玻璃）

用户要的是**安静的黑色半透磨砂玻璃**，不是 Liquid Glass。不要加：彩色环境光、封面取色、玻璃边缘渐变高光、按下缩放回弹。**所有浮在页面上的东西都是同一种「面板」**（用户点名喜欢阅读页的悬浮播放面板）：`panel()`——四周留空 12dp、圆角 28、一条均匀细边。顶栏有标题时是一条悬浮胶囊；没有标题时（书库、设置、书本详情）不画长条，返回键是左上角一个独立的小圆面板、操作按钮是右上角一个小胶囊——长条里只放一个按钮会显得整条都像按钮却点不动，播放器、译文卡、提示条、底部弹出面板（左右下各留 8dp）、对话框都用它。不要再加单独悬浮的圆形玻璃按钮。功能保持克制，不加用户没要的个性化选项。

- 颜色只用 `ui/theme/Palette`：近黑微暖底 `#141311` + 暖浅灰正文 `#D9D4CB`（约 12:1；纯白配纯黑 21:1 会产生光晕、久读刺眼，是调研后定的，不要改回纯黑纯白）、层级靠同一文字色的透明度；唯一强调色是暖琥珀 `Palette.Accent`，只给可点的东西，实心琥珀按钮上的字用 `Palette.OnAccent`。
- 组件在 `ui/design/`：`GlassScaffold`（底色 + 浮动栏，`overlay` 拿到栏高）、`GlassTopBar`（悬浮胶囊，可选 `onTitleClick`、`quiet` 自动淡出）、`GlassIconButton`（默认无底，`filled` 为卡片内的浅底圆）、`Section`/`ListRow`/`RowDivider`、`SegmentedControl`、`Stepper`、`PillButton`、`GlassSheet`、`GlassAlert`、`FeedbackOverlay`、`CoverArt`。不要直接用 Material 的 Scaffold/TopAppBar/AlertDialog/Card。
- 真模糊（`glass()` / `panel()`，同一种中性黑烟熏：模糊 10dp、压暗 25%）只用于压在内容上的东西：顶栏、播放面板、译文卡、提示条；随内容滚动的卡片用 `card()`（纯色），省 GPU。玻璃要透得出东西：滚轮文字只在屏幕最边缘 5% 淡出，必须延伸到栏底下；模糊半径别调大，大了细笔画会被抹成一片灰。
- 圆角只用 12（按钮、分段控件）/ 20（设置页分组卡片，带同样的细边）/ 24（提示条）/ 28（所有面板：顶栏、播放器、译文卡、弹出面板、对话框）/ 全圆（播放键、图标按钮）。动效 ~200ms 缓出，不用弹簧。
- 选中用对勾，状态用形状区分（不只靠颜色），点击反馈用 `pressable()`：按下瞬间一层浅色高光、抬起淡出，不缩放；放在 `clip(shape)` 之后。
- 应用图标：比格贴纸（`res/mipmap-*`，暖白底 `#FBF6EE`），固定不换；感叹号是图标的一部分，不要去掉。
