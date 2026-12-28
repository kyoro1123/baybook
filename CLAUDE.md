# Baybook

安卓电子书阅读器（EPUB、MOBI/AZW3、TXT），像音乐播放器一样既能读也能听：ZONOS3-Mini 在手机上实时生成朗读（不联网、不需要服务器），分段滚轮让文字跟着声音一段一段走；点「译文」用 Hy-MT 在手机上翻译当前段（中英互译）。

- **文档只有三份**，不要再加：`docs/design.md`（做什么 + 怎么做，含调参记录）、README（给外人看，`README.md` 英文为主页，`README.zh-CN.md` 中文，各自地道地写，改一份要同步另一份；写成产品介绍的样子：图为主、话少、不列参数，技术内容只放在最后折叠的「给开发者」里）、本文件（怎么干活 + 定过的规矩）。新决定写进其中一处。
- **三根支柱**：读听之间的分段（`domain/text`）、实时朗读（`data/speech` + `app/src/main/cpp`）、简单的中英学习（点「译文」看当前段译文）。不加别的。
- **一切为核心体验服务**（用户 2026-12 定）：力气花在读、听、看译文上。配套功能（模型下载、设置、存储……）够用就好：优先交给系统，不为少见情况加机制和按钮，「最佳实践」不等于做全。不写「以防万一」的代码：只为真出现过的问题加判断、缓存、重试和宽限，能重来一次就好的不做合并和恢复。动手前先想它在应用里有多重要，再决定写多少代码；拿不准就先说方案。
- 界面功能保持克制，不加用户没要的个性化选项。

## 工作方式

用户**不看代码**，只在手机上验收。因此：

- 每次交付用中文、非技术语言说明改了什么、在手机上怎么验收（点哪里、应该看到什么）。
- 「完成」的定义：编译通过 + `testDebugUnitTest` 全绿 + `lintDebug` 0 error；改了界面就看一遍截图（深色和 `_light` 都看），对齐要量，不能只看。能装机就装到手机上。
- 提交信息用中文 conventional 风格（`feat(reader): …`、`fix(queue): …`）。代码注释用英文，写「为什么」。
- 只在用户要求时 push；不要提交 `local.properties`、keystore、`books/`。
- 发版：用户决定改哪一位版本号（前两位变了，应用内才提示）。改 `app/build.gradle.kts` 的 `versionName`，推 `v*` 标签，CI 构建并发布；再把自动生成的说明换成中英双语的更新内容。

## 环境（Windows，无 Android Studio）

工具全部用 Scoop 装在用户目录，版本已 `scoop hold` 锁定；清单在 `~/scoopfile.json`（换机 `scoop import`）。

- JDK 21：Scoop `java/temurin21-jdk`（`JAVA_HOME` = `~\scoop\apps\temurin21-jdk\current`）
- Android SDK（命令行版）：Scoop `main/android-clt`（`ANDROID_HOME` = `~\scoop\apps\android-clt\current`），adb、sdkmanager 已在 PATH
- 签名：`~\.android\readio.jks`，备份在 `OneDrive\Backups\readio\`；路径与密码在 `local.properties`（路径里的 `:` 要写成 `\:`，否则 lint 报错），键是 `BAYBOOK_KEYSTORE` / `BAYBOOK_KEYSTORE_PASSWORD`。debug/release 同一把钥匙。钥匙文件名、里面的别名 `readio`、CI secrets `READIO_KEYSTORE_B64` / `READIO_KEYSTORE_PASSWORD` 沿用改名前的，不要改（改了旧钥匙对不上）
- Rust：Scoop `main/rustup-gnu`（GNU 版自带链接器，不需要 Visual Studio），工具链 1.100.1 + `aarch64-linux-android` 目标
- 原生构建（朗读与翻译从源码编译）：sdkmanager 装的 NDK `30.0.16248370` 与 CMake `4.1.2`；Scoop `python`（ggml 配置时要）、`ninja`
- 源码是子模块：`git submodule update --init`，再 `git -C third_party/zonos3 submodule update --init --depth 1 servers/ggml/ggml third_party/zyphra-textnorm`（fusealign 是服务端用的，不要拉）
- 跑 gradle 前的 PowerShell 环境：`JAVA_HOME`、`ANDROID_HOME`、`RUSTUP_HOME`、`CARGO_HOME` 若没有就从用户环境变量读（`$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME","User")`，其余同理）；把 `~\scoop\apps\python\current`、`~\scoop\shims`、`$env:CARGO_HOME\bin` 加到 `Path` 前面
- GitHub：gh 已登录，网络偶尔不稳，失败先重试；`git push` 报 schannel 握手失败时用 `git -c http.sslBackend=openssl push`
- 本地素材：图标原图、选音色用的录音、README 展示图的原始截图（`readme-screenshots\`，只换一张时其余的不用重拍）、功耗测试的脚本和原始数据（`power-test-2026-12\`）归档在 `OneDrive\Backups\readio\source-material\`；测试书在根目录 `books/`（有版权，不提交）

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

`tools/`：`readme-images/slides.ps1` 用手机真截图生成 README 的展示图（拍哪几张、怎么拍写在脚本开头；图里只出现公有领域的书）；`tts-ab/` 是朗读调参的电脑端对比工具（搭建写在 `run.py` 开头）。

## 测试与截图

- 能在 JVM 上验证的逻辑就写成纯函数：`domain/text`（分句/分组）、`domain/reader/ReaderMachine`（阅读器状态机）、`domain/book/BookCleaner`（导入清洗）、`data/book/EpubPaths`。改它们先改测试。
- `ScreenshotTest` 用 Robolectric 在 JVM 上渲染界面写成 PNG。玻璃在 JVM 上不折射，显示为降级的不透明色；布局、字号、颜色是真实的。默认中文深色，`_en` 是英文版，`_light` 是浅色。新增界面时：把 Screen 拆成「接 ViewModel 的外壳」+「只吃状态的 Content」，在测试里给 Content 喂假数据。
- 改颜色跑 `PaletteTest`；调清洗规则跑 `BookReportTest`，看 `app/build/reports/books/`。

## 架构要点

### 导入与文本

- `data/book` 把各格式读成 `SourceBook`，`BookCleaner` 清洗后每章存成纯文本（`files/texts/<书>/<n>.txt`），原文件留在 `files/sources/`。
- 清洗规则只收通用现象，不为个别书加规则，不用模型。判断线：好书被我们的处理弄坏才算 edge case，要修；书自己脏（标题重复、漏空格、丢换行）不管。
- 一个 EPUB 文件里装着好几章时，在目录指向的标题处切开，只认全书重复出现的最高一级标题（`EpubReader.chapters`）。
- 章名（EPUB 和 Kindle 共用 `ChapterNames`）依次取：书自带的目录、文件开头的标题或像标题的短行、所在的卷名（第二个起加序号）；不拿正文第一句当章名。全书有重名的（每卷都有「1」），前面加上目录里它所属的卷名：「第一卷 沙丘 · 1」。目录是平的就看标题：只出现一次、紧压在常见章名上面的那个标题是卷名。书里手工做的目录页（几乎全是书内链接）去掉链接、留下标题。
- **句子是唯一的位置单位**（进度按句索引存，实际总落在某段的第一句）；段是显示和朗读的单位。改读取、清洗、分句规则必须同步提升 `TextPipeline.VERSION`，否则已导入的书进度会错位（分组不影响句子，不用提升，只是旧的声音缓存用不上）。
- 分段目标约 100 字、按原书段落走（`ChapterText.group`），不是设置项；每段 40–160 单位（中文一字一单位、英文一词四单位；一句话本身更长时单独成段）。太短的并到邻段（模型念几个词时会把最后一个词的尾音重复几遍），最长保证一屏放得下。
- **一句话绝不拆到两段**：引号里的话平时算一整句，超过 160 才按引号里自己的句号分开；只有超过 240（一屏放不下）的单句才在逗号处切。
- **Room 改表结构必须写 Migration**（当前版本 3；写在 `AppDatabase.kt` 的 `MIGRATIONS`，每加一条就在 `MigrationTest` 里从旧版本的表结构走一遍）。没有 Migration 会直接报错，而不是清空用户的书库。版本 2 是 2.0 的基线，1.x 的版本 1 直接丢弃重建；2.0 起不为旧版本做兼容代码。

### 阅读页交互

所有按钮只遵守 `ReaderMachine` 开头的三条规则：

1. **一个位置两个把手**（滚轮、进度条）：拖动时声音暂停，松手从新位置继续（原来在读就接着读），轻点进度条不动。
2. **同一时间最多开一样东西**（目录、译文、设置）：自己的按钮开和关，点别的按钮就换成别的，返回（手势和左上角都算）、碰页面、动位置都只是收起它，朗读自己往下走不收。
3. **译文和朗读不同时存在**：打开译文就暂停，不管怎么收起都恢复原状，声音一开始或位置一变译文就收起（在 `on()` 里统一执行，不靠各个按钮记得）。

- 页面还在滚时按的播放和「译文」不会丢，停稳了再生效。「什么开着」只存在 `ReaderState.open`，界面不另记，不为某两个按钮的组合单写判断。加新控件先想它属于哪条规则，并让 `ReaderMachineTest` 里「每种状态 × 每个事件」的穷举测试覆盖它。
- 点一段从那段开头读起（声音按段生成，没有逐句高亮）。程序触发的移动（朗读换段、点段、跳转）用约 1.2 秒、两头缓的滑动；段内不动。不要直接跳。
- 播放栏三个键：播放在正中，左边「译文」、右边「设置」，图标下都有字。字号、语速、音色、定时都在「设置」里，字号在最上面（试过单独放顶栏，用户觉得分开太麻烦）。
- 目录、译文、设置都不另弹面板，由胶囊自己长大（用户 2026-12-24 定，分开的面板看着割裂）：点标题，顶栏往下拉出章节列表，页面不变暗；点「译文」或「设置」，播放栏往上长出来，播放键一直在下面，打开时按钮变琥珀。动画用 `drawerEnter`/`drawerExit`，文字不动、玻璃展开。播放时顶栏收成只含书名的胶囊。
- 没有上一章/下一章按钮，换章走章节列表。每本书都有查找框，就是关键词查找，和书库共用 `finding`；不做中文数字换算。
- 不做「回到刚才的位置」提示（做过，用户用了觉得多余）。
- 每章各记进度，书库显示整本书百分比（按句数算）。
- 离开阅读页（返回书库）就停止朗读；回桌面、锁屏继续读。同一时刻只有一个声音：音色试听的播放器也申请音频焦点，系统会自动暂停正在朗读的书，不要另写协调代码。
- 音色只列本书语言的（中英文各 4 个，写明口音）。
- 系统控件（灵动岛、锁屏、通知、耳机）：只有播放/暂停、上一段/下一段（`SystemControls` + `ParagraphSkips`，上一段总是直接回上一段）。读条是当前这一段的真实时长和位置，不给拖动和 ±10 秒（试过按字数估整章，落点不准，删掉了）。封面没有图的书用 `generatedCoverFile` 生成同款封面图交给系统。

### 书库

- 星星、语言、删除在「⋯」打开的底部面板 `BookSheet` 里，「⋯」是唯一入口。**全应用不用长按**（用户 2026-12-24 定），点封面、书名都是打开书。
- 书库标题下七颗星一直都在，平时空心，点一下变实心、只看这一种（没有书就说一句），再点或按返回恢复；和书的面板里那排星星同一个规则。查找按书名或作者筛选（`domain/book/BookSearch`），可以和星星叠加。
- 排序只有两种，在「书库」标题右端点一下就换：最近阅读、书名（`domain/book/BookOrder`，用系统的对照表和排序规则：先按字母分组，中文按拼音首字母和英文共用 A–Z，数字、日文等归到最后的 #；同一字母里中文在前，逐字比到底，数字按大小，不计标点）。星星和查找决定显示哪些，排序决定怎么排，互相叠加。不猜、不去掉书名的相同前缀：分不清是网站名还是系列名。应用里不能改书名（用户 2026-12-25 定的）。
- 按书名排时，封面右边的空白里有一条字母栏（`LetterBar`），固定列出 A–Z 和 #，不统计有哪些字母（用户 2026-12-25 定的）；没有书的字母跳到后面最近的一个，和安卓自己的做法一样；手指按着滑，书库直接跟到那个字母，左边显示一个大字母，每换一个字母 `Tick`。查找时不显示。
- 导入在系统文件界面里一次多选，一本一本来；不做选文件夹：安卓 11 起不许应用选「下载」文件夹。完全相同的文件跳过。点导入先撤掉查找和星星、回到书库顶部，新书不会来了却看不见。全部顺利不出提示，有没导进去的才说一句（`ImportNotice`）。
- 卡片的书名只占一行（放不下的横向滚动），让同排卡片对齐。名字类文字都要想好太长时怎么办：一行省略、横向滚动或允许两行，位置数字这类信息不能被挤掉。

### 朗读

- 一章 = 一张播放列表，每段一个 `speech://` URI（`SpeechRequest`）；`PlaybackService` 的 ExoPlayer 通过 `SpeechDataSource` 向 `SpeechSynthesizer` 要声音（缓存命中读文件，否则一条边生成边读的流）。不写预取：ExoPlayer 自己的缓冲往后读就是抢跑。合成器单线程、最新请求优先。声音 44.1 kHz 单声道。
- 缓存按内容寻址（`SpeechCache`，2 GB LRU）；改模型文件或合成参数要提升 `SpeechRequest.ENGINE_VERSION`。
- 合成与界面怎么分 CPU/GPU 交给系统调度，应用里不写让路、暂停合成之类的调度。
- 送进模型的文字只做最少的清理（`cleanForTts`）：删网址、给没有结尾标点的段补句号、去掉中文字间的空格；标点原样保留，停顿交给模型自己判断。每段给模型同一档响度和清亮度（`tts_jni.cpp` 的 `condition_buckets`），不对生成的声音做增益处理。
- 要在几种方案里挑一个的调参先在电脑上用 `tools/tts-ab` 对真书 A/B，结论记在 design.md「调参记录」；明显的修正（比如文字被删错了）直接改，装机听。
- 原生层两个库，都只用 CPU：`libbaybook_tts.so`（Zyphra 官方运行时的核心，源文件在 CMakeLists 里逐个列出，升级子模块后链接报错就是上游挪了文件；`patches/` 里是我们自己给 ggml 打的补丁，打不上就看上游是否已经改好）与 `libbaybook_mt.so`（上游 llama.cpp）。两份 ggml 互不可见（全部符号隐藏）。
- 说慢或说烫，先用 `simpleperf` 量时间花在哪个函数上再改（design.md「性能记录」）。线程数不能超过系统此刻给的核心数，否则几乎停住（`fit_threads`）。
- 生成循环照官方服务端逐帧走，开着 LACI 对齐守卫（漏念、卡住、念过头时退回重念），取消是循环每帧看一眼标记。数字、符号读法用官方 zyphra-textnorm（版本锁在 `app/src/main/cpp/rust-toolchain.toml`）。语气控制 steer.gguf 运行时支持，暂未接入。
- 音色是 `assets/voices/<id>.npy`（896 字节声纹）：加音色就是加一个文件、一个枚举、两份字符串，来源写进 `assets/licenses/voices-NOTICE.txt`。

### 翻译、下载、更新

- `Translator`（Hy-MT 1.8B）：提示词、采样参数、对话格式都照腾讯模型卡的默认写法，不自己加东西（带上一段作背景试过，会译错段）；结果存盘缓存、闲置 2 分钟卸载模型。与朗读轮流用 CPU、绝不并行（`InferenceGate` 双向互斥；并行实测两边都慢数倍），所以不预翻、不跟随朗读。
- `ModelStore` 用系统下载管理器下载模型（流量也允许，大小已标明由用户决定）；点下载弹出 `SourceSheet`，魔搭社区、Hugging Face、hf-mirror 各显示实测速度，用户自己选；校验 SHA-256；失败就重试重选，不加暂停、续传、自动换源。
- `UpdateStore`：书库顶部只提示版本号前两位变了的，叉号忽略该版本；设置页「下载」第一行永远是应用自己，和模型行同一个组件（`DownloadRow`），小修也在这里能下，永远只给最新的一个；正在用的版本号始终在设置页最下面「关于」一栏。发布的安装包名 `app-release.apk` 不能改，旧版本靠它下载。应用只负责下到「下载」文件夹，不弹安装、不要安装权限（怕打断读书）；装好后自动删掉安装包。有要紧事必须让每个人知道时，书库弹一次更新日志（`NewsSheet`，底部面板，每条一个小标题加几个短点，所有人看到的一样，换文案时把 `SettingsStore.NEWS` 加一；用户 2026-12-29 定）。不加单独的更新面板、更新说明页、推送、后台定时检查、强制更新、国内下载源。

### 文字与语言

- 错误：抛 `AppException(code, detail)`；错误码在 `ui/error/ErrorText.kt` 一处映射成文案，从不显示异常原文。
- 所有给人看的字都在 `res/values/strings.xml`（中文，默认）与 `res/values-en/strings.xml`（英文），代码里不写中文字面量；两份缺一条 lint 会报错。ViewModel 只传 `@StringRes Int`，到界面再 `stringResource`；`domain` 不碰 Android 资源。
- 文案越短越好：标题、按钮已经说清楚的不再加说明，说明最多一句短话，出错提示只说「怎么了 + 怎么办」；全部出错提示看截图 `errors.png`。
- 界面语言和书的语言是两回事：书的语言决定朗读和翻译方向。界面语言切换用系统的按应用语言（Android 13+，`AppLanguage`），不自己存。

## 视觉

用户要的是**安静的半透磨砂玻璃，加一点点炫技**。深浅两套主题共用同一种玻璃，只有背景色和字色不同。试过整套 Liquid Glass（每个控件都是带流光的玻璃），用户觉得像「玻璃里挖槽再嵌玻璃」，当天改回。

### 玻璃

- **一个面板只有一块玻璃，玻璃上不叠玻璃**：`panel()` 只给浮在页面上的东西（顶栏、播放器、提示条、弹出面板、对话框），四周留空 12dp、圆角 28；面板里和列表里的一切都是平的：不填色、不描边、不挖槽、不加光。
- 炫技只有一处：面板外缘折射背后的文字，左上角亮一小段、右下角淡淡一点。不要加彩色环境光、封面取色、按下缩放回弹、自己会动的光；不要给面板染色（琥珀色译文玻璃用户觉得不搭，去掉了）。
- **玻璃没有自己的颜色**：不往上盖半透明的颜色，而是着色器的 `through` 把背后的画面和空白页面作比较，明暗差压小（差得越多压得越狠，黑白封面都盖不住字），颜色大体保留。空白页面上的玻璃是页面底色提亮 5%（`Colours.Glass`，由 `Background` 推算）。两套主题不许分开调参数；曲线两端对准用户认可的黑磨砂，改动后深色要和以前的截图比。
- 三档透明度：`Regular`（栏、播放器，模糊 6dp）、`Soft`（打开译文时的播放器，模糊 14dp、透七成）、`Thick`（拉出目录的顶栏、展开设置的播放器、弹出面板、对话框，模糊 24dp，背后只剩明暗，不能透出字）。译文这一档是用户亲自调的：`Thick` 像纯白，`Regular` 压在长段落上字会透出来。
- 实现：每个页面外面包一层 `BackdropHost`（在 `NavGraph`，弹出面板也在里面），`GlassScaffold` 把页面录进一个图层，`panel()` 把它模糊后用 AGSL 着色器折射（安卓 13+；更低版本和 JVM 截图里是不透明的 `Palette.Glass`）。投影也在着色器里画，只画在面板外。取样只能在面板宽度以内，屏幕外的内容系统会裁掉、读出来是黑的。滚轮文字在屏幕上下各 10% 内淡出，必须延伸到栏底下，玻璃才有东西可折射。不引第三方玻璃库。
- 顶栏有标题时是一条悬浮胶囊；没有标题时（书库、设置）不画长条，返回键是左上角一个独立的小圆面板、操作按钮是右上角一个小胶囊。不要再加别的单独悬浮的圆形玻璃按钮。底部弹出面板和播放器左右对齐，最高占屏 85%，上方总露出一截页面可点、可下拉关闭；选项多的设置用一排分段按钮，不用一行一个的列表。
- 译文左侧一条和正文等高的琥珀竖线（像引文），和亮着的「译文」键呼应，靠它和页面区分。

### 颜色

- 只用 `ui/theme/Palette`（`Theme.kt` 里 `DarkColours`、`LightColours` 两套值、同一组角色），不要在别处写颜色值。深色：近黑微暖底 `#161513` + 暖浅灰字 `#DDD8CF`；浅色：暖纸底 `#F5F1E9` + 暖深灰字 `#2C2925`；都约 13:1（纯黑配纯白会产生光晕、久读刺眼，不要用）。
- 浮着的面板比页面亮一级，层级靠同一文字色的透明度，唯一强调色是琥珀 `Palette.Accent`（浅色下是深琥珀），只给可点的东西和「当前选中」。
- 正文对比度 9–15:1，次要文字、琥珀、红字在每种面板上都不低于 4.5:1（`PaletteTest`）。窗口底色 `res/values/colors.xml`、`res/values-night/colors.xml` 要和两套 `Background` 一致。
- 外观（跟随系统 / 浅色 / 深色，默认跟随系统）在设置页，用系统的按应用夜间模式（`Appearance`）；切换时界面不重建，朗读不断。

### 对齐

**左右只有一条线**：页面和面板上的一切（字、封面、细线、图标）都从边缘往里 20dp 开始，只用 `PageInset` 这一个常量，元件自己带好（`Section` 里外都一样），调用处不再写数字。图标比它的方框小、触摸区又比图标大，要按**看得见的笔画**对齐，用 `Modifier.outset()` 往外让，触摸区不缩小。`ListRow` 的高度只由文字决定，行尾放按钮不会把这一行撑高。2–4dp 的偏差肉眼看不出来，要量截图里笔画的左右边（一屏 3 像素 = 1dp），互相差不到 1dp 才算齐。

**上下看远近**：小标题离自己的内容要比离上一组近（约 20dp 对 30dp 以上）；间距也按看得见的笔画算，触摸区多出来的空白要扣掉（`outset(bottom)`），星星那一排上下因此都是 28dp。图标旁边带文字居中时，图标框里的空白同样要扣掉，否则整行会偏。

### 字体

- 界面和中文正文用系统黑体（深色底上宋体细横画发虚）；长段文字（正文、译文）的字体只看文字的语言，由 `proseStyle(language, size)` 一处决定（字体、字距 0、行距 1.6）：英文用 Literata，只一个常规字重，强调靠亮度不靠加粗。译文字号跟着正文走一半（`translationSize`）。
- 界面文字只有七个字号（`Type.kt`）：34 页面大标题、22 空书库、20 面板标题、17 行标题和正文、15 选项／提示／书名、13 第二行小字、12 图标下的字；最小 12，字距一律 0。
- 要读的字用 `Label` 或 `SecondaryLabel`；`TertiaryLabel` 对比度不够，只给不可点的和装饰。

### 控件

- 组件在 `ui/design/`：`GlassScaffold`（底色 + 浮动栏，`overlay` 拿到栏高）、`GlassTopBar`（可选 `onTitleClick`、`quiet` 自动淡出）、`CornerButtons`、`GlassSearchBar`、`GlassIconButton`（无底）、`Section`/`ListRow`/`RowDivider`、`ChosenTick`（单选列表的对勾）、`SegmentedControl`、`Stepper`、`PillButton`（实心，一页只有一个）、`TextAction`（行尾的琥珀色文字按钮）、`GlassSheet`、`GlassAlert`、`FeedbackOverlay`、`CoverArt`。不要直接用 Material 的 Scaffold/TopAppBar/AlertDialog/Card。
- 控件都是平的：分段控件选中的字变亮、底下一条琥珀短线滑过去；步进器、试听键、次要按钮（下载、清除）只有字或图标，没有淡色填充（压在玻璃上像一块脏痕）；分组没有外框，只用细分隔线和留白。实心只留给播放键和每个面板上唯一的主操作。
- 开和关用行尾的文字按钮（`TextAction`，和「清除」一样），写点了会怎样：开着写「关闭」，关着写「开启」；标题旁一颗小灯珠 `Lamp` 显示状态，绿是在用、红是没在用；手机不支持时按钮变灰、灯珠是红的。只有「NPU 加速」一处（用户 2026-12-28 定的；拨动开关、发光的电源键、单独的灯珠、分段控件都试过，觉得突兀）。
- 琥珀色标记「当前选中」全应用一致：分段控件的短线、章节列表的竖条、音色的对勾、打开着的「译文」「设置」键。状态图标用正文色的对勾，不用绿色徽章；状态用形状区分，不只靠颜色。
- 危险操作（删除本书）是细线下单独一行的红字加垃圾桶图标，没有底色。
- 点击反馈全应用只有一种 `pressable()`：按下时字和图标变暗、抬起淡回，不画高光方块，不缩放。
- 圆角只用 20（书库里的下载提示）/ 24（提示条）/ 28（所有面板）/ 全圆（按钮、控件）。

### 动效

- 缓出、不用弹簧，三档时长（`ui/design/Glass.kt`）：原地变化（淡入淡出、图标互换、颜色）`MOTION_MS` 200；会长大、收起、滑入的 `PANEL_MOTION_MS` 300；不是用户触发、自己淡去的 `AMBIENT_MOTION_MS` 400。按下变暗是唯一例外：立即变暗，松开 180 ms 淡回。
- 任何状态切换都不能一帧跳变：图标互换用淡入淡出（`Crossfade`、`crossFade()`），内容换了高度也变的用 `AnimatedContent` 带尺寸过渡，列表增删用 `animateItem()`。系统「移除动画」打开时自动变成瞬间。
- 提示条用 `FloatingPanel`：整块保持形状，从所属的边滑出 24dp 并淡入，原路返回，不要用展开/收起去裁它。别的淡入玻璃的地方用 `shadeRoom()` 给阴影留位置，否则阴影会被裁成方形。弹出面板里的选择用 `SheetScope.close()` 关闭，不要直接调 onDismiss（会一帧消失）。

### 闪卡

- `ui/design/Foil.kt` 管手势和倾斜，`FoilShaders.kt` 是各种箔面，照 pokemon-cards-css 逐层移植，数值、混合方式、滤镜都用原版的（项目因此用 GPL-3.0，不用它的图片）。
- 每本书最多一颗星，七颗星各一种箔面，没有星的书也有一种，都是用户点名的：没有星 Trainer Gallery、红 V Full Art、金 Secret Rare、绿 Amazing Rare、蓝 Holofoil Rare、紫 VMax Alternate、粉 Trainer Full Art、彩虹 Rainbow Rare。
- **没碰的时候就是原封面，一点效果都不加**；碰到才倾斜、反光，**不为看清书名调淡**（用户比过调淡的版本，觉得丑）。
- 原版靠每张卡手工画的压纹，这里由 `engraving` 按封面的明暗算出顺着轮廓弯的刻线；金卡、彩虹卡碰到时把封面也染成那样。
- 书架上横着划封面是玩卡片，竖着划照常滚动，点一下打开书；书的面板里碰到就动。不用陀螺仪、不自己动、背景不加任何东西。安卓 12 上只有倾斜。
- 改效果要用深色封面和浅色封面各看一遍，并和原站的真卡比，不要只比它的 CSS（没有压纹图的 CSS 暗淡得多）。

### 触感

`ui/design/Haptics.kt`，只用系统自带的几种，每种只有一个意思：`Tick` 亲手换到另一个选项或位置；`ToggleOn/Off` 给播放/暂停键、试听键和「译文」；`Reject` 表示做不成。只配合读者自己的操作；只是带去别处的（返回、设置、搜索、打开面板、选章节、对话框、下载）不震，朗读换段、换章、定时到点都不震（人可能睡着了）。不加应用内的开关，不加任何提示音。

### 图标

边境牧羊犬贴纸（`res/mipmap-*`，暖白底 `#FBF6EE`），固定不换。以前的比格贴纸模仿的是有版权的表情包，不要再用。系统会统一裁切图标，做不到无底贴纸；整只狗连头顶的三道喊叫线都要在前景中心 66dp 的安全圆内。各密度的图标和 `docs/images/icon.png` 都从归档里的原图 `Shouting Chibi Border Collie Sticker.png` 生成。
