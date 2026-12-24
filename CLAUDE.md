# Baybook

安卓电子书阅读器（EPUB、MOBI/AZW3、TXT），像音乐播放器一样既能读也能听：ZONOS3-Mini 在手机上实时生成朗读（不联网、不需要服务器），分段滚轮让文字跟着声音一段一段走；点「译文」用 Hy-MT 在手机上翻译当前段（中英互译）。

- 设计文档只有一份：`docs/design.md`（做什么 + 怎么做）。README 给外人看（`README.md` 英文为主页，`README.zh-CN.md` 中文，两份各自地道地写，改一份要同步另一份）。不要再加文档，新决定写进这两处之一。
- 三根支柱：读听之间的分段（`domain/text`）、实时朗读（`data/speech` + `app/src/main/cpp`）、简单的中英学习（点「译文」看当前段译文）。不加别的。
- **一切为核心体验服务**（用户 2026-12 定的原则）：力气花在读、听、看译文上。配套功能（模型下载、设置、存储……）够用就好：优先交给系统，不为少见情况加机制和按钮，「最佳实践」不等于做全。不写「以防万一」的代码：只为真出现过的问题加判断、缓存、重试和宽限，能重来一次就好的不做合并和恢复。动手前先想它在应用里有多重要，再决定写多少代码；拿不准就先说方案。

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
- 签名：`~\.android\readio.jks`，备份在 `OneDrive\Backups\readio\`；路径与密码在 `local.properties`（路径里的 `:` 要写成 `\:`，否则 lint 报错）。debug/release 同一把钥匙，`local.properties` 的键是 `BAYBOOK_KEYSTORE` / `BAYBOOK_KEYSTORE_PASSWORD`；钥匙文件名和里面的别名 `readio`、CI secrets `READIO_KEYSTORE_B64` / `READIO_KEYSTORE_PASSWORD` 沿用改名前的，不要改（改了旧钥匙对不上）
- Rust：Scoop `main/rustup-gnu`（GNU 版自带链接器，不需要 Visual Studio），工具链 1.100.1 + `aarch64-linux-android` 目标；PowerShell 里 `RUSTUP_HOME`、`CARGO_HOME` 从用户环境变量读，`$env:CARGO_HOME\bin` 加进 `Path`。
- 原生构建（朗读与翻译从源码编译）：sdkmanager 装的 NDK `30.0.16248370` 与 CMake `4.1.2`；Scoop `python`（ggml 配置时要）、`ninja`。在 PowerShell 里把 `~\scoop\apps\python\current`、`~\scoop\shims` 加到 `Path` 前面再跑 gradle。源码是子模块：`git submodule update --init`，再 `git -C third_party/zonos3 submodule update --init --depth 1 servers/ggml/ggml`（换成 `servers/ggml/ggml third_party/zyphra-textnorm` 两个；fusealign 是服务端用的，不要拉）。
- GitHub：gh 已登录；网络偶尔连不上 GitHub 附件存储（下载 Actions artifact 会超时），失败先重试。
- 若 shell 里没有 `JAVA_HOME`/`ANDROID_HOME`（刚装完、终端没重开），从用户环境变量读：PowerShell 里 `$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME","User")`，`ANDROID_HOME`、`Path` 同理。

## 命令

```bash
./gradlew assembleDebug                 # APK → app/build/outputs/apk/debug/app-debug.apk（首次含原生编译，约 10 分钟）
./gradlew testDebugUnitTest             # 单测 + 截图渲染（约 1 分钟）
./gradlew testDebugUnitTest --tests "*ScreenshotTest*"   # 只渲染截图 → app/build/screenshots/*.png
./gradlew lintDebug                     # 报告 → app/build/reports/lint-results-debug.html
./gradlew assembleRelease               # R8 + 签名
```

装到手机（无线调试，手机与电脑同一 Wi-Fi；配对一次即可，端口每次开关无线调试会变）：

```bash
adb pair <IP>:<配对端口> <六位码>        # 仅首次
adb connect <IP>:<端口>
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push <模型>.gguf /sdcard/Android/data/app.baybook/files/models/   # 开发时免下载
adb logcat -v time *:W | grep -i baybook   # 崩溃与告警
adb exec-out screencap -p > shot.png      # 看手机当前屏幕
```

## 截图自查

`app/src/test/.../ui/ScreenshotTest.kt` 用 Robolectric 在 JVM 上渲染界面写成 PNG，改界面后用 Read 打开看。玻璃在 JVM 上不折射，显示为降级的不透明色；布局、字号、颜色是真实的。新增界面时：把 Screen 拆成「接 ViewModel 的外壳」+「只吃状态的 Content」，在测试里给 Content 喂假数据。

## 架构要点

- 能在 JVM 上验证的逻辑就写成纯函数：`domain/text`（分句/分组）、`domain/reader/ReaderMachine`（阅读器状态机）、`domain/book/BookCleaner`（导入清洗）、`data/book/EpubPaths`。改它们先改测试。
- 导入：`data/book` 把各格式读成 `SourceBook`，`BookCleaner` 清洗后每章存成纯文本（`files/texts/<书>/<n>.txt`），原文件留在 `files/sources/`。清洗规则只收通用现象，不为个别书加规则，不用模型。判断线：好书被我们的处理弄坏才算 edge case，要修；书自己脏（标题重复、漏空格、丢换行）不管。调规则时把书放进根目录 `books/`（不提交，有版权），跑 `BookReportTest` 看 `app/build/reports/books/`。
- 阅读页交互：点一段从那段开头读起（声音按段生成，没有逐句高亮）；没有上一章/下一章按钮（换章走标题下拉的章节列表，每本书都有查找框，不按章数判断；就是关键词查找，和书库共用 `finding`；不做中文数字换算，用户嫌麻烦）；不做「回到刚才的位置」提示（2026-12-24 做过，用户用了觉得多余，删掉了）；每章各记进度，书库显示整本书百分比（按句数算）。分段目标约 100 字、按原书段落走（`ChapterText.group`），不是设置项；每段 40–160 单位（中文一字一单位、英文一词四单位；一句话本身更长时单独成段）：太短的段并到邻段（模型念几个词时会把最后一个词的尾音重复几遍），最长保证一屏放得下。**一句话绝不拆到两段**：引号里的话平时算一整句，超过 160 才按引号里自己的句号分开；只有超过 240（一屏放不下）的单句才在逗号处切。播放栏三个键：播放在正中，左边「译文」、右边「设置」，图标下都有字；字号、语速、音色、定时都在「设置」里，字号在最上面（试过把字号单独放顶栏，用户觉得分开太麻烦）；星星、语言、删除在书库的「⋯」，是一个底部弹出面板 `BookSheet`，不是单独的页面，「⋯」是唯一入口。**全应用不用长按**（用户 2026-12-24 定的：短按长按各一个效果太麻烦），点封面、书名都是打开书。阅读页所有按钮只遵守 `ReaderMachine` 开头的三条规则：①一个位置两个把手（滚轮、进度条），拖动时声音暂停，松手从新位置继续（原来在读就接着读），轻点进度条不动；②同一时间最多开一样东西（目录、译文、设置）：自己的按钮开和关，点别的按钮就换成别的，返回（手势和左上角都算）、碰页面、动位置都只是收起它，朗读自己往下走不收；③译文和朗读不同时存在，打开译文就暂停，不管怎么收起都恢复原状，声音一开始或位置一变译文就收起（在 `on()` 里统一执行，不靠各个按钮记得）。页面还在滚时按的播放和「译文」不会丢，停稳了再生效。「什么开着」只存在 `ReaderState.open`，界面不另记，不为某两个按钮的组合单写判断。加新控件先想它属于哪条规则，并让 `ReaderMachineTest` 里「每种状态 × 每个事件」的穷举测试覆盖它。程序触发的移动（朗读换段、点段、跳转）用约 1.2 秒、两头缓的滑动；段内不动。不要直接跳。合成与界面怎么分 CPU/GPU 交给系统调度，应用里不写让路、暂停合成之类的调度（以前的 `Hold` 已删）。播放时顶栏收成只含书名的胶囊。目录、译文、设置都不另弹面板，由胶囊自己长大（用户 2026-12-24 定的：分开的面板看着割裂）：点标题，顶栏往下拉出章节列表，点页面、返回或再点标题收起，页面不变暗；点「译文」或「设置」，播放栏往上长出译文或设置（播放键一直在下面，可以边听边换音色），打开时按钮变琥珀。同时只开一个。动画用 `drawerEnter`/`drawerExit`，文字不动、玻璃展开。系统控件（灵动岛、锁屏、通知、耳机）：只有播放/暂停、上一段/下一段（`SystemControls` + `ParagraphSkips`，上一段总是直接回上一段）；读条是当前这一段的真实时长和位置（声音生成完时由 `SpeechExtractor` 报出），不给拖动和 ±10 秒：试过按字数估整章进度条（2026-12），灵动岛上能拖、落点不准，删掉了；封面没有图的书用 `generatedCoverFile` 生成同款封面图交给系统。离开阅读页（返回书库）就停止朗读；回桌面、锁屏继续读。同一时刻只有一个声音：音色试听的播放器也申请音频焦点，系统会自动暂停正在朗读的书，不要另写协调代码。音色只列本书语言的（中英文各 4 个，写明口音）。书库卡片的书名只占一行（放不下的横向滚动），让同排卡片对齐；查找按书名或作者筛选（`domain/book/BookSearch`），可以和星星颜色叠加；书库标题下七颗星一直都在，平时都是空心，点一下变实心、只看这一种（没有书就说一句），再点或按返回恢复（和书的面板里那排星星同一个规则，用户定的）。名字类文字都要想好太长时怎么办：一行省略、横向滚动或允许两行，位置数字这类信息不能被挤掉。
- 实时朗读：一章 = 一张播放列表，每段一个 `speech://` URI（`SpeechRequest`）；`PlaybackService` 的 ExoPlayer 通过 `SpeechDataSource` 向 `SpeechSynthesizer` 要声音（缓存命中读文件，否则一条边生成边读的流）。不写预取：ExoPlayer 自己的缓冲往后读就是抢跑。合成器单线程、最新请求优先。声音缓存按内容寻址（`SpeechCache`，2 GB LRU）；改模型文件或合成参数要提升 `SpeechRequest.ENGINE_VERSION`。要在几种方案里挑一个的调参（条件值、采样参数之类）先在电脑上用 `tools/tts-ab` 对真书 A/B（搭建写在 `run.py` 开头；同目录还有 `laci.py` 对齐守卫开关对比、`pauses.py` 停顿标记、`silence.py` 量段首段尾与段间静音（也能量手机上取出的声音缓存）；2026-12 的结论在 design.md「调参记录」）；明显的修正（比如送进模型的文字被删错了）直接改，装机听。送进模型的文字只做最少的清理（`cleanForTts`）：删网址、给没有结尾标点的段补句号、去掉中文字间的空格；标点（破折号、省略号、引号、括号）原样保留，停顿交给模型自己判断。声音 44.1 kHz 单声道。
- 原生层两个库，都只用 CPU：`libbaybook_tts.so`（Zyphra 官方运行时 `third_party/zonos3/servers/ggml` 的核心：主干 + 声码器，源文件在 CMakeLists 里逐个列出，升级子模块后链接报错就是上游挪了文件）与 `libbaybook_mt.so`（上游 llama.cpp）。两份 ggml 互不可见（全部符号隐藏）。模型下载 backbone-ptq 与 zac-keep2 两个文件。音色是 `assets/voices/<id>.npy`（896 字节声纹），加音色就是加一个文件、一个枚举、两份字符串，来源写进 `assets/licenses/voices-NOTICE.txt`。生成循环照官方服务端的写法逐帧走，开着 LACI 对齐守卫（漏念、卡住、念过头时退回重念；中英文对齐头编译时嵌入），取消是循环每帧看一眼取消标记（见 `tts_jni.cpp`）。数字、符号读法用官方 zyphra-textnorm（Rust，cargo 编成静态库，只带中英文；版本锁在 `app/src/main/cpp/rust-toolchain.toml`）；每段都给模型同一档响度和清亮度（条件行，见 `tts_jni.cpp` 的 `condition_buckets`），不对生成的声音做增益处理。语气控制 steer.gguf 运行时支持，暂未接入。
- 句子是唯一的位置单位（进度按句索引存，实际总落在某段的第一句）；段是显示和朗读的单位。改分句/清洗规则必须同步提升 `TextPipeline.VERSION`，否则已导入的书进度会错位（分组不影响句子，不用提升，只是旧的声音缓存用不上）。
- **Room 改表结构必须写 Migration**（当前版本 3，多了书的星星；写在 `AppDatabase.kt` 的 `MIGRATIONS`，每加一条就在 `MigrationTest` 里从旧版本的表结构走一遍；版本 2 是 2.0 的基线；只有 1.x 的版本 1 被直接丢弃重建，书从 `files/sources/` 的原文件自动找回）。从 2 起没有 Migration 会直接报错，而不是清空用户的书库。2.0 起不为旧版本做兼容代码。
- 翻译：`Translator`（Hy-MT 1.8B），带上一段作背景、结果存盘缓存、闲置 2 分钟卸载模型；与朗读轮流用 CPU、绝不并行（`InferenceGate` 双向互斥；并行实测两边都慢数倍），所以不预翻、不跟随朗读。模型由 `ModelStore` 用系统下载管理器下载（流量也允许，大小已标明由用户决定；点下载弹出 `SourceSheet`，魔搭社区、Hugging Face、hf-mirror 各显示实测速度，用户自己选；校验 SHA-256；失败就重试重选，不加暂停、续传、自动换源）。
- 应用更新（`UpdateStore`）：首页只提示版本号前两位变了的（3.2 → 3.3），叉号忽略该版本；设置页「下载」第一行永远是应用自己，和模型行同一个组件（`DownloadRow`），小修也在这里能下，永远只给最新的一个；正在用的版本号始终在设置页最下面「关于」一栏（用户要的，有新版本时也看得到）。发版时由用户决定改哪一位。发布的安装包名 `app-release.apk` 不能改，旧版本靠它下载。应用只负责下到「下载」文件夹，不弹安装、不要安装权限（用户 2026-12-24 定的，怕打断读书）；装好后自动删掉安装包。不加单独的更新面板、更新说明页、推送、后台定时检查、强制更新、国内下载源。
- 错误：抛 `AppException(code, detail)`；错误码在 `ui/error/ErrorText.kt` 一处映射成文案（字符串资源），从不显示异常原文。
- 界面中英双语：所有给人看的字都在 `res/values/strings.xml`（中文，默认）与 `res/values-en/strings.xml`（英文），代码里不写中文字面量；两份缺一条 lint 会报错。文案越短越好：标题、按钮已经说清楚的不再加说明，说明最多一句短话，出错提示只说「怎么了 + 怎么办」；全部出错提示看截图 `errors.png`。ViewModel 只传 `@StringRes Int`，到界面再 `stringResource`。切换在设置页顶部，用系统的按应用语言（Android 13+，`AppLanguage`），不自己存。界面语言和书的语言是两回事：书的语言决定朗读和翻译方向。音色的名字和介绍也在资源里（`VoicePicker` 的 `Speaker.words`），`domain` 不碰 Android 资源。截图测试默认中文，`_en` 结尾的是英文版。

## 视觉（深浅两套主题共用同一种玻璃，只有背景色和字色不同；只在面板外缘有折射和光）

用户要的是**安静的半透磨砂玻璃，加一点点炫技**（先只有黑色，2026-12-24 加了浅色）。2026-12-24 试过整套 Liquid Glass（棕底、每个控件都是带流光的玻璃），用户觉得不如以前、控件像「玻璃里挖槽再嵌玻璃」，当天改回。定下的规则：**一个面板只有一块玻璃，玻璃上不叠玻璃**（苹果 WWDC25「Meet Liquid Glass」同样明说）——`panel()` 只给浮在页面上的东西（顶栏、播放器、译文卡、提示条、弹出面板、对话框），四周留空 12dp、圆角 28；面板里和列表里的一切都是平的：不填色、不描边、不挖槽、不加光。炫技只有一处：面板外缘折射背后的文字，左上角亮一小段、右下角淡淡一点。不要加彩色环境光、封面取色、按下缩放回弹、自己会动的光。顶栏有标题时是一条悬浮胶囊；没有标题时（书库、设置）不画长条，返回键是左上角一个独立的小圆面板、操作按钮是右上角一个小胶囊——长条里只放一个按钮会显得整条都像按钮却点不动，播放器、提示条、底部弹出面板（四周同样留 12dp，和播放器左右对齐，最高占屏 85%，上方总露出一截页面可点、可下拉关闭；选项多的设置用一排分段按钮而不是一行一个的列表）、对话框都用它。不要再加单独悬浮的圆形玻璃按钮。功能保持克制，不加用户没要的个性化选项。

- 颜色只用 `ui/theme/Palette`（`Theme.kt` 里 `DarkColours`、`LightColours` 两套值、同一组角色），不要在别处写颜色值。深色：近黑微暖底 `#161513` + 暖浅灰字 `#DDD8CF`；浅色：暖纸底 `#F5F1E9` + 暖深灰字 `#2C2925`；都约 13:1（纯黑配纯白 21:1 会产生光晕、久读刺眼，不要用）。两套都是：浮着的面板比页面亮一级（越近越亮），层级靠同一文字色的透明度，唯一强调色是琥珀 `Palette.Accent`（浅色下是深琥珀，亮琥珀在纸色上读不清），只给可点的东西。改颜色跑 `PaletteTest`：正文 9–15:1，次要文字、琥珀、红字在每种面板上都不低于 4.5:1。窗口底色 `res/values/colors.xml`、`res/values-night/colors.xml` 要和两套 `Background` 一致。外观（跟随系统 / 浅色 / 深色，默认跟随系统）在设置页，用系统的按应用夜间模式（`Appearance`）；切换时界面不重建，朗读不断。截图每张都有深色和 `_light` 两份，改界面两份都看。
- **左右只有一条线**：页面和面板上的一切（字、封面、细线、图标）都从边缘往里 20dp 开始，只用 `PageInset` 这一个常量，元件自己带好（`Section` 里外都一样），调用处不再写数字。图标比它的方框小、触摸区又比图标大，要按**看得见的笔画**对齐，用 `Modifier.outset()` 往外让，触摸区不缩小。`ListRow` 的高度只由文字决定，行尾放按钮不会把这一行撑高。改了界面不能只看截图：2–4dp 的偏差肉眼看不出来，要量截图里笔画的左右边（一屏 3 像素 = 1dp），互相差不到 1dp 才算齐。
- 组件在 `ui/design/`：`GlassScaffold`（底色 + 浮动栏，`overlay` 拿到栏高）、`GlassTopBar`（有标题的悬浮胶囊，可选 `onTitleClick`、`quiet` 自动淡出）、`CornerButtons`（没有标题的页面：左上角返回、右上角操作）、`GlassSearchBar`、`GlassIconButton`（无底）、`Section`/`ListRow`/`RowDivider`、`ChosenTick`（单选列表的对勾）、`SegmentedControl`、`Stepper`、`PillButton`（实心，一页只有一个）、`TextAction`（行尾的琥珀色文字按钮）、`GlassSheet`、`GlassAlert`、`FeedbackOverlay`、`CoverArt`。不要直接用 Material 的 Scaffold/TopAppBar/AlertDialog/Card。
- 玻璃的实现：每个页面外面包一层 `BackdropHost`（在 `NavGraph`，弹出面板也在里面，所以面板和对话框也能透出同一页），`GlassScaffold` 把页面录进一个图层，`panel()` 把它模糊后用 AGSL 着色器折射（安卓 13+；更低的版本和 JVM 截图里是不透明的 `Palette.Glass`）。三档透明度：`Regular`（栏、播放器，模糊 6dp）、`Soft`（译文卡，模糊 14dp、透七成）、`Thick`（弹出面板、对话框，模糊 24dp、透得少，背后只剩明暗，不能透出字）。**玻璃没有自己的颜色**（苹果的规范；用户 2026-12-24 指出浅色面板像「压了一层白底」）：不往上盖半透明的颜色，而是着色器的 `through` 把背后的画面和空白页面作比较，明暗差压小（差得越多压得越狠，白封面、黑封面都盖不住字），颜色大体保留。空白页面上的玻璃就是页面底色提亮 5%（`Colours.Glass`，由 `Background` 推算，不单独配色）。投影也在着色器里画，只画在面板外，背后有东西时深、空白处淡；取样只能在面板宽度以内，屏幕外的内容系统会裁掉、读出来是黑的。两套主题不许再分开调参数；曲线两端对准的是用户认可的黑磨砂，改动后深色要和以前的截图比。滚轮文字在屏幕上下各 10% 内淡出，必须延伸到栏底下，玻璃才有东西可折射。不引第三方玻璃库（Haze 已去掉，Kyant 的库要求更高的 Kotlin）。
- 字体：界面和中文正文用系统黑体（深色底上宋体细横画发虚）；长段文字（正文、译文）的字体只看文字的语言，由 `proseStyle(language, size)` 一处决定（字体、字距 0、行距 1.6 都在这里）：英文用 Literata（`res/font`，OFL 许可证在 `assets/licenses`），只一个常规字重——强调靠亮度不靠加粗。界面文字只有七个字号（`Type.kt`）：34 页面大标题、22 空书库、20 面板标题、17 行标题和正文、15 选项／提示／书名、13 第二行小字、12 图标下的字；最小 12（汉字笔画密，11 看不清），字距一律 0（苹果的负字距是给它自己的字体的，会挤汉字）。要读的字用 `Label` 或 `SecondaryLabel`，`TertiaryLabel` 对比度不够，只给不可点的和装饰。译文字号跟着正文走一半（`translationSize`）。
- 控件都是平的：分段控件的选项直接排在面板上，选中的字变亮、底下一条琥珀短线滑过去（没有槽、没有底色；试过整格淡色胶囊，用户觉得突兀）。琥珀色标记「当前选中」全应用一致：分段控件的短线、章节列表的竖条、音色的对勾；「译文」键亮着时图标和字变琥珀；步进器、试听键、次要按钮（下载、清除）只有字或图标，没有淡色填充：淡色块压在玻璃上像一块脏痕，在行里又比正文还抢眼（用户 2026-12-24 指出）；分组（`Section`）没有外框，只用细分隔线和留白。实心只留给播放键和每个面板上唯一的主操作（琥珀实心）。状态图标用正文色的对勾，不用绿色徽章。
- 圆角只用 20（书库里的下载提示）/ 24（提示条）/ 28（所有面板：顶栏、播放器、译文卡、弹出面板、对话框）/ 全圆（按钮、分段控件、步进器、播放键、图标按钮）。动效缓出、不用弹簧，三档时长（`ui/design/Glass.kt`，依据 NN/g 的 100–500 ms 与 Material 的面板 300 ms）：原地变化（淡入淡出、图标互换、对勾、颜色）`MOTION_MS` 200；会长大、收起、滑入的（译文卡、展开的行、提示条、弹出面板、页面切换）`PANEL_MOTION_MS` 300；不是用户触发、自己淡去的（阅读时顶栏变暗）`AMBIENT_MOTION_MS` 400。原地变化两个方向时长相同；浮动面板（提示条）用 `FloatingPanel`（给阴影留了位置，直接淡入玻璃会把阴影裁成方形，别的淡入玻璃的地方用 `shadeRoom()`）：整块保持形状，从所属的边滑出 24dp 并淡入（300，先快后慢），原路返回（250，先慢后快），不要用展开/收起去裁它；弹出面板里的选择用 `SheetScope.close()` 关闭（滑下去），不要直接调 onDismiss（会一帧消失）。按下变暗是唯一例外：按下立即变暗，松开 180 ms 淡回。任何状态切换都不能一帧跳变：图标互换用淡入淡出（`Crossfade`），内容换了高度也变的（译文卡「正在翻译」→译文、下载按钮→进度环→对勾）用 `AnimatedContent` 带尺寸过渡，开关的填充用颜色渐变，列表增删用 `animateItem()`。系统「移除动画」打开时这些自动变成瞬间。危险操作（删除本书）是细线下单独一行的红字加垃圾桶图标，没有底色。
- 播放器里有译文时玻璃会柔一点（`GlassStyle.Soft`，随展开渐变；顶栏拉出目录时是 `Thick`：`Thick` 用户嫌像纯白，`Regular` 压在正在读的长段落上字会透出来、显得突兀），左侧一条和正文等高的琥珀竖线（像引文），和亮着的「译文」键呼应，靠它和页面、播放器区分。以前是整块琥珀色玻璃，用户 2026-12-24 觉得黄底和整体不搭，去掉了；不要再给面板染色。
- 闪卡（`ui/design/Foil.kt` 管手势和倾斜，`FoilShaders.kt` 是各种箔面）：每本书最多一颗星。八种箔面是用户 2026-12-25 从 pokemon-cards-css 里点名的，七颗星各一种，没有星的书也有一种：没有星 Trainer Gallery（柔和珠光，没有花纹，最不抢封面，因为这样的书最多）、红 V Full Art（斜切金属光）、金 Secret Rare（金箔闪粉）、绿 Amazing Rare（星尘）、蓝 Holofoil Rare（竖光柱）、紫 VMax Alternate（大片斜色带加闪粉）、粉 Trainer Full Art（更淡的斜光加细纹）、彩虹 Rainbow Rare（细纹加彩色闪粉）。**没碰的时候就是原封面，一点效果都不加**（和原版一样；以前有星的封面平时盖着淡淡一层，用户指出来的），碰到才倾斜、反光。照原版逐层移植，数值、混合方式、滤镜都用原版的，**不为看清书名调淡**（用户 2026-12-25 比过调淡的版本，觉得丑，定了用忠实版，碰着时书名看不清也没关系）。原版好看还靠每张卡手工画的压纹，这里由 `engraving` 按封面的明暗算出顺着轮廓弯的刻线；原版的金卡、彩虹卡本来就印成金色和彩虹色，所以这两种碰到时把封面也染成那样（这一层是我们加的）。不用它的图片。项目因移植它而用 GPL-3.0。书架上横着划封面是玩卡片，竖着划照常滚动，点一下打开书；书的面板里碰到就动。不用陀螺仪、不自己动、背景不加任何东西。安卓 12 上没有箔面和反光，只有倾斜。改效果要用深色封面和浅色封面各看一遍，并和原站的真卡比，不要只比它的 CSS：没有压纹图的 CSS 比真卡暗淡得多。
- 选中用对勾，状态用形状区分（不只靠颜色），点击反馈全应用只有一种 `pressable()`：按下时按钮上的字和图标变暗、抬起淡回，不画任何高光方块（灰色方块压在玻璃上像另一个控件），不缩放；按钮自己的填充和描边写在它前面，不跟着变暗。
- 触感（`ui/design/Haptics.kt`）：只用系统自带的几种，每种只有一个意思——`Tick` 亲手换到另一个选项或位置（滚轮、进度条、点一段、选音色、分段按钮、字号、星星）、`ToggleOn/Off` 给播放/暂停键、试听键和「译文」（都是手动开关）、`Reject` 表示做不成（字号到头、红点提示条）。只配合读者自己的操作（锁屏、耳机上的播放暂停不经过应用界面，不震）；只是带去别处的（返回、设置、搜索、打开面板、选章节、对话框、下载）不震，画面变了就是回应，处处都震等于没震：朗读换段、换章、定时到点都不震（人可能睡着了）。不加应用内的开关，系统的触感反馈开关已经管着。不加任何提示音：应用的声音就是朗读，别的声音只会叠在上面（依据苹果、Material、安卓的触感与声音规范，2026-12 调研）。
- 应用图标：边境牧羊犬贴纸（`res/mipmap-*`，暖白底 `#FBF6EE`），固定不换。以前的比格贴纸模仿的是有版权的表情包，已换掉，不要再用。试过透明底：HyperOS 启动器把透明背景层填成黑色，改成非自适应图标又被放进白色圆盘——系统图标样式统一裁切，应用内做不到无底贴纸；头顶的三道喊叫线是图标的一部分，不要去掉：整只狗连喊叫线都要在前景中心 66dp 的安全圆内（现在最远 31dp），圆形图标的启动器会裁掉圆外的部分。各密度的图标和 README 顶部的 `docs/images/icon.png` 都从根目录的原图 `Shouting Chibi Border Collie Sticker.png`（不提交）生成。README 的展示图用 `tools/readme-images/slides.ps1` 从手机真截图生成（拍哪几张、怎么拍写在脚本开头）；图里只出现公有领域的书，不拍用户书库里有版权的书。
