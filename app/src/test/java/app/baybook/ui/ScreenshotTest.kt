package app.baybook.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.data.device.NpuState
import app.baybook.data.model.DownloadState
import app.baybook.data.model.ModelPack
import app.baybook.data.model.ModelSource
import app.baybook.data.update.AppUpdate
import app.baybook.data.speech.Asked
import app.baybook.data.speech.SavedSpeech
import app.baybook.data.speech.Saving
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Book
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.ChapterInfo
import app.baybook.domain.model.Language
import app.baybook.domain.model.Release
import app.baybook.domain.model.Speaker
import app.baybook.domain.model.Star
import app.baybook.domain.reader.Drawer
import app.baybook.domain.reader.ReaderState
import app.baybook.domain.text.ChapterText
import app.baybook.ui.design.AlertPanel
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.Notice
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.SizeSlider
import app.baybook.ui.design.TextAction
import app.baybook.ui.design.panel
import app.baybook.ui.error.describe
import app.baybook.ui.library.SavedSpeechList
import app.baybook.ui.library.SpeechRow
import app.baybook.ui.library.BookDetails
import app.baybook.ui.library.ImportProgress
import app.baybook.ui.library.LibraryContent
import app.baybook.ui.reader.ChapterList
import app.baybook.ui.reader.ChapterRow
import app.baybook.ui.reader.ReaderContent
import app.baybook.ui.library.NewsList
import app.baybook.ui.reader.ReaderUiState
import app.baybook.ui.reader.ReadingSettings
import app.baybook.ui.reader.SleepOption
import app.baybook.ui.reader.TranslationState
import app.baybook.ui.settings.Appearance
import app.baybook.ui.settings.SettingsContent
import app.baybook.ui.settings.SourceList
import app.baybook.ui.theme.BaybookTheme
import app.baybook.ui.theme.Palette
import app.baybook.ui.voice.VoiceList
import app.baybook.ui.voice.VoiceUiState
import java.io.File
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screens rendered on the JVM and written to `app/build/screenshots/`.
 *
 * Not a golden-image comparison: these exist so a change to the UI can be looked at —
 * by whoever is making it — before it reaches a phone. There is no backdrop, so panels are
 * their plain fallback, without the lens; layout, type, colour and edges are faithful.
 * Each in the dark and, as `_light`, in the light. In Chinese, the default; the `_en`
 * shots show the same screens with English words.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-w393dp-h852dp-xxhdpi", application = Application::class)
class ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun library() = shoot("library") {
        LibraryContent(
            books = Books,
            progress = Books.associate { it.id to 0.37f },
            importing = null,
            error = null,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    @Config(qualifiers = "+en")
    fun library_en() = shoot("library_en") {
        LibraryContent(
            books = Books,
            progress = Books.associate { it.id to 0.37f },
            importing = null,
            error = null,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_by_title() = shoot("library_by_title") {
        LibraryContent(
            books = Books, importing = ImportProgress(3, 12), error = null, byTitle = true,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_letters() = shoot("library_letters", finger = Offset(0.98f, 0.5f)) {
        val names = listOf("白夜行", "Dracula", "斗破苍穹", "Frankenstein", "活着", "空之境界", "Moby Dick", "诡秘之主", "三体", "The Count of Monte Cristo", "围城", "1984")
        LibraryContent(
            books = names.map { book(it, it, "", 12, 0) }, importing = null, error = null, byTitle = true,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_star() = shoot("library_star") {
        LibraryContent(
            books = Books, importing = null, error = null, star = Star.GOLD,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_star_none() = shoot("library_star_none") {
        LibraryContent(
            books = Books, importing = null, error = null, star = Star.GREEN,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_search() = shoot("library_search") {
        LibraryContent(
            books = Books, importing = null, error = null, query = "三",
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_search_none() = shoot("library_search_none") {
        LibraryContent(
            books = Books, importing = null, error = null, query = "百年孤独",
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_large_font() = shoot("library_large_font", fontScale = 1.5f) {
        LibraryContent(
            books = Books,
            progress = Books.associate { it.id to 0.37f },
            importing = null,
            error = null,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun reader_large_font() = shoot("reader_large_font", fontScale = 1.5f) { Reader(ReaderFixture) }

    @Test
    fun library_empty() = shoot("library_empty") {
        LibraryContent(
            books = emptyList(), importing = null, error = null, needsVoice = true,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_voice_downloading() = shoot("library_voice_downloading") {
        LibraryContent(
            books = emptyList(), importing = null, error = null, needsVoice = true, voiceDownload = 42,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun reader_playing() = shoot("reader_playing") { Reader(ReaderFixture) }

    @Test
    fun reader_english() = shoot("reader_english") {
        val text = ChapterText.of(
            listOf(
                "It was the best of times, it was the worst of times, it was the age of wisdom, it was the age of foolishness.",
                "It was the epoch of belief, it was the epoch of incredulity, it was the season of Light, it was the season of Darkness.",
                "We had everything before us, we had nothing before us, we were all going direct to Heaven, we were all going direct the other way.",
                "There were a king with a large jaw and a queen with a plain face, on the throne of England.",
            )
        )
        Reader(
            ReaderFixture.copy(
                bookTitle = "A Tale of Two Cities",
                language = Language.EN,
                chapter = Chapter("c1", "b1", "Book the First", 0, text, text.group(150)),
                reader = ReaderState(sentence = 2, playing = true),
            )
        )
    }

    @Test
    fun reader_translation() = shoot("reader_translation") { Reader(TranslationFixture) }

    @Test
    @Config(qualifiers = "+en")
    fun reader_translation_en() = shoot("reader_translation_en") { Reader(TranslationFixture) }

    private val TranslationFixture get() = ReaderFixture.copy(
        reader = ReaderState(sentence = 4, open = Drawer.Translation),
        translation = TranslationState(
            source = "…",
            translated = "It was the best of times, it was the worst of times; it was the age of wisdom, it was the age of foolishness; it was the epoch of belief, it was the epoch of incredulity; it was the season of Light, it was the season of Darkness; it was the spring of hope, it was the winter of despair.",
        ),
    )

    @Test
    fun reader_no_voice() = shoot("reader_no_voice") {
        Reader(ReaderFixture.copy(needsVoice = true, reader = ReaderState(sentence = 0)))
    }

    @Test
    fun reader_voice_downloading() = shoot("reader_voice_downloading") {
        Reader(ReaderFixture.copy(needsVoice = true, voiceDownload = 42, reader = ReaderState(sentence = 0)))
    }

    /** A phone the models cannot run on: a page to read, and no download it could not use. */
    @Test
    fun reader_cannot_speak() = shoot("reader_cannot_speak") {
        Reader(ReaderFixture.copy(needsVoice = true, canSpeak = false, reader = ReaderState(sentence = 0)))
    }

    @Test
    fun reader_sleep_timer() = shoot("reader_sleep_timer") { Reader(ReaderFixture, sleepLeft = "23 分") }

    @Test
    fun reader_no_translator() = shoot("reader_no_translator") {
        Reader(TranslationFixture.copy(translation = TranslationState(source = "…", failure = ErrorCode.MODEL_MISSING)))
    }

    private val Chapters400 = List(400) { ChapterRow("c$it", "第${it + 1}章 夜行", it, 40, if (it < 119) 40 else if (it == 119) 12 else 0) }

    @Test
    fun chapters() = shoot("chapters") { Chapters("") }

    @Test
    fun chapters_found() = shoot("chapters_found") { Chapters("30") }

    @Test
    fun chapters_none() = shoot("chapters_none") { Chapters("无此章") }

    @Composable
    private fun Chapters(query: String) {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(8.dp).panel()) {
                ChapterList(Chapters400, "c119", onOpen = {}, initialQuery = query)
            }
        }
    }

    @Test
    fun reader_chapters() = shoot("reader_chapters") { Reader(ReaderFixture, drawer = Drawer.Chapters) }

    @Test
    fun reader_settings() = shoot("reader_settings") { Reader(ReaderFixture, drawer = Drawer.Settings) }

    @Test
    @Config(qualifiers = "+en")
    fun reader_settings_en() = shoot("reader_settings_en") { Reader(ReaderFixture, drawer = Drawer.Settings) }

    @Test
    fun reader_settings_large_font() =
        shoot("reader_settings_large_font", fontScale = 1.5f) { Reader(ReaderFixture, drawer = Drawer.Settings) }

    @Test
    fun reader_error() = shoot("reader_error") {
        Reader(ReaderFixture.copy(reader = ReaderState(sentence = 4), error = R.string.error_tts_failed))
    }

    /** Every notice that can come up, since nobody can make most of them happen on purpose. */
    @Test
    fun errors() = shoot("errors") { Errors() }

    @Test
    @Config(qualifiers = "+en")
    fun errors_en() = shoot("errors_en") { Errors() }

    @Composable
    private fun Errors() {
        Column(
            Modifier.fillMaxSize().background(Palette.Background),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val words = ErrorCode.entries.map { it.describe() } +
                listOf(R.string.error_playback_unavailable, R.string.error_no_readable_chapters, R.string.error_speech_not_saved)
            words.forEach { Notice(stringResource(it)) }
            Notice(stringResource(R.string.import_left_out, 12, 2))
        }
    }

    /** The sheet's contents in a panel: the sheet itself needs a window Robolectric cannot draw. */
    @Test
    fun book_details() = shoot("book_details") { Details() }

    @Test
    fun book_voices() = shoot("book_voices") { Sheet { VoiceList(VoiceUiState(), {}, {}, {}) } }

    @Composable
    private fun Details() = Sheet {
        BookDetails(
            Books[0], onStar = {}, onLanguage = {}, speechNow = { stringResource(R.string.speech_saving_at, 2, 4) },
            onVoices = {}, onSpeech = {}, onDelete = {},
        )
    }

    @Composable
    private fun Sheet(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(8.dp).panel()) { content() }
        }
    }

    @Test
    fun saved_speech() = shoot("saved_speech") { Speech() }

    @Test
    fun saved_speech_running() = shoot("saved_speech_running") { Speech(saving = Saving(listOf("c118", "c119", "c120", "c121").map { Asked("b", it) })) }

    @Test
    fun saved_speech_paused() = shoot("saved_speech_paused") { Speech(saving = Saving(listOf("c118", "c119", "c120", "c121").map { Asked("b", it) }, paused = true)) }

    @Test
    fun saved_speech_error() = shoot("saved_speech_error") {
        Speech(saving = Saving(listOf(Asked("b", "c119")), paused = true, error = ErrorCode.DISK_FULL))
    }

    @Test
    @Config(qualifiers = "+en")
    fun saved_speech_error_en() = shoot("saved_speech_error_en") {
        Speech(saving = Saving(listOf(Asked("b", "c119")), paused = true, error = ErrorCode.MODEL_MISSING))
    }

    /** Another chapter picked out than the one being read: one on its way, and one not asked for. */
    @Test
    fun saved_speech_picked() = shoot("saved_speech_picked") { Speech(saving = Saving(listOf("c119", "c120").map { Asked("b", it) }), picked = "c120") }

    @Test
    fun saved_speech_picked_missing() = shoot("saved_speech_picked_missing") { Speech(picked = "c124") }

    @Test
    @Config(qualifiers = "+en")
    fun saved_speech_picked_en() = shoot("saved_speech_picked_en") { Speech(picked = "c118") }

    @Test
    fun book_deleting() = shoot("book_deleting") {
        Details()
        Box(Modifier.fillMaxSize().background(Palette.Scrim), contentAlignment = Alignment.Center) {
            AlertPanel(stringResource(R.string.delete_book_title), stringResource(R.string.delete_book_message, Books[0].title), {}, {})
        }
    }

    @Test
    fun settings_stopping() = shoot("settings_stopping") {
        Settings(Language.ZH)
        Box(Modifier.fillMaxSize().background(Palette.Scrim), contentAlignment = Alignment.Center) {
            AlertPanel(stringResource(R.string.stop_download), stringResource(R.string.stop_download_message), {}, {})
        }
    }

    /** What deletes everything stays where it is with nothing to do. */
    @Test
    fun saved_speech_none() = shoot("saved_speech_none") { Speech(all = 0f) }

    @Test
    fun saved_speech_all() = shoot("saved_speech_all") { Speech(all = 1f) }

    @Test
    fun saved_speech_found() = shoot("saved_speech_found") { Speech(query = "30") }

    @Test
    @Config(qualifiers = "+en")
    fun saved_speech_en() = shoot("saved_speech_en") { Speech(saving = Saving(listOf("c119", "c120").map { Asked("b", it) })) }

    @Test
    fun saved_speech_large_font() = shoot("saved_speech_large_font", fontScale = 1.5f) { Speech(saving = Saving(listOf("c119", "c120").map { Asked("b", it) })) }

    @Composable
    private fun Speech(saving: Saving? = null, query: String = "", all: Float? = null, picked: String? = null) {
        val rows = List(400) {
            val saved = when { it == 122 -> null; all != null -> all; it < 119 -> 1f; it == 119 && saving != null -> 0.42f; else -> 0f }
            SpeechRow("c$it", if (it == 122) "插图" else if (it == 124) "第125章 一个名字特别长的章节，长到一行怎么也放不下，只好折到第二行" else "第${it + 1}章 夜行", it, saved)
        }
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(8.dp).fillMaxHeight(0.8f).panel()) {
                SavedSpeechList(
                    rows, "c119", Speaker.ZH_FEMALE_2, "b",
                    SavedSpeech(rows.associate { it.id to (it.saved ?: 0f) }, mapOf("b" to if (all == 0f) 0 else 1_290_000_000), saving),
                    onBack = {}, onSave = {}, onRemove = {}, onPause = {}, onResume = {}, Modifier.padding(top = 19.dp, bottom = 8.dp), query, picked,
                )
            }
        }
    }

    @Test
    fun sources() = shoot("sources") { Sources() }

    @Test
    @Config(qualifiers = "+en")
    fun sources_en() = shoot("sources_en") { Sources() }

    @Test
    fun news() = shoot("news") { News() }

    @Test
    @Config(qualifiers = "+en")
    fun news_en() = shoot("news_en") { News() }

    @Composable
    private fun News() {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(12.dp).panel()) { NewsList(onDone = {}) }
        }
    }

    @Composable
    private fun Sources() {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(8.dp).panel()) {
                SourceList(
                    measure = {
                        when (it) {
                            ModelSource.MODELSCOPE -> 4_400_000
                            ModelSource.HUGGINGFACE -> 0
                            ModelSource.HF_MIRROR -> awaitCancellation()
                        }
                    },
                    onPick = {},
                )
            }
        }
    }

    @Test
    fun library_update() = shoot("library_update") {
        LibraryContent(
            books = Books,
            importing = null,
            error = null,
            newVersion = "3.3",
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    /** The new version at each stage, in the row it shares with the models. */
    @Test
    fun settings_update_ready() = shoot("settings_update_ready") { Settings(Language.ZH, DownloadState.Ready) }

    @Test
    @Config(qualifiers = "+en")
    fun settings_update_ready_en() = shoot("settings_update_ready_en") { Settings(Language.EN, DownloadState.Ready) }

    @Test
    fun settings_update() = shoot("settings_update") { Settings(Language.ZH, DownloadState.Missing) }

    @Test
    fun settings_update_failed() = shoot("settings_update_failed") { Settings(Language.ZH, DownloadState.Failed) }

    @Test
    @Config(qualifiers = "+h1100dp") // The whole page, down to the last row.
    fun settings() = shoot("settings") { Settings(Language.ZH) }

    @Test
    @Config(qualifiers = "+en-h1100dp")
    fun settings_en() = shoot("settings_en") { Settings(Language.EN) }

    @Test
    @Config(qualifiers = "+en")
    fun reader_en() = shoot("reader_en") { Reader(ReaderFixture) }

    @Test
    fun settings_npu_off() = shoot("settings_npu_off") { Settings(Language.ZH, npu = NpuState(on = false)) }

    @Test
    fun settings_npu_failed() = shoot("settings_npu_failed") { Settings(Language.ZH, npu = NpuState(on = true, failed = true)) }

    @Test
    fun settings_npu_unsupported() = shoot("settings_npu_unsupported") { Settings(Language.ZH, npu = NpuState(on = false, supported = false)) }

    @Composable
    private fun Settings(language: Language, update: DownloadState? = null, npu: NpuState? = NpuState(on = true)) {
        SettingsContent(
            appLanguage = language,
            onAppLanguage = {},
            appearance = Appearance.SYSTEM,
            onAppearance = {},
            packs = mapOf(ModelPack.SPEECH to DownloadState.Missing, ModelPack.TRANSLATION to DownloadState.Downloading(0.42f)),
            packBytes = mapOf(ModelPack.SPEECH to 1_115_476_064L, ModelPack.TRANSLATION to 1_348_432_160L),
            supported = true,
            npu = npu,
            onNpu = {},
            cacheBytes = 312L * 1024 * 1024,
            version = "1.0 (abc1234)",
            update = update?.let { AppUpdate(Release(3, 3), onShelf = true, download = it) },
            onBack = {}, onDownload = {}, onClearCache = {},
        )
    }

    @Test
    fun components() = shoot("components") {
        GlassScaffold(topBar = {
            Column {
                GlassTopBar(title = "组件", subtitle = "样张", onBack = {})
                // Listening: the bar drawn in to the title alone.
                GlassTopBar(title = "魍魉之匣", subtitle = "第一章 · 8/163", onBack = {}, quiet = true)
            }
        }) { padding ->
            Column(Modifier.padding(padding)) {
                Section(header = "分段控件") {
                    SegmentedControl(listOf("中文", "English"), 0, {})
                }
                Section(header = "行", footer = "注释文字落在卡片下方。") {
                    ListRow("朗读模型", subtitle = "已就绪 · 1063 MB")
                    RowDivider()
                    ListRow("书库")
                }
                Section(header = "字号", value = "17") { SizeSlider(17, 13..28, {}, "字号") }
                Box(Modifier.padding(16.dp)) { PillButton("下载", {}) }
                Box(Modifier.padding(horizontal = 16.dp)) { TextAction("清除", {}) }
            }
        }
    }

    @Composable
    private fun Reader(state: ReaderUiState, sleepLeft: String? = null, drawer: Drawer? = null) {
        ReaderContent(
            state = if (drawer == null) state else state.copy(reader = state.reader.copy(open = drawer)), fontSize = 17, sleepLeft = sleepLeft,
            onBack = {}, chapters = Chapters400, onChapterOpen = {},
            settings = {
                ReadingSettings(17, {}, 1f, {}, savedOnly = false, onSavedOnly = {}, SleepOption.OFF, {})
            },
            onModels = {},
            onPlayPause = {}, onToggle = {}, onClose = {}, onTapChunk = {},
            onTouchDown = {}, onScrolledToChunk = {}, onScrub = {}, onTouchUp = {},
            onDismissError = {},
        )
    }

    /**
     * [fontScale] stands in for the phone's font size setting, which Robolectric cannot set;
     * [finger] rests there, in shares of the screen.
     */
    private fun shoot(name: String, fontScale: Float = 1f, finger: Offset? = null, content: @Composable () -> Unit) {
        var dark by mutableStateOf(true)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale * fontScale),
            ) {
                BaybookTheme(dark) { Box(Modifier.fillMaxSize()) { content() } }
            }
        }
        if (finger != null) compose.onRoot().performTouchInput { down(percentOffset(finger.x, finger.y)) }
        capture(name)
        dark = false
        capture("${name}_light")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        // Drawn straight from the view rather than through captureToImage, which waits
        // for a redraw signal Robolectric never sends.
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File(System.getProperty("baybook.screenshots") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        fun book(id: String, title: String, author: String, chapters: Int, at: Int) = Book(
            id = id, title = title, author = author, coverImagePath = null,
            chapters = List(chapters) { ChapterInfo("$id-$it", "第 ${it + 1} 章", it, 40) },
            language = Language.ZH, voiceId = "",
            lastChapterId = if (at > 0) "$id-${at - 1}" else null,
        )

        val Books = listOf(
            book("1", "月之珊瑚", "奈须蘑菇", 12, 3).copy(star = Star.PURPLE),
            book("2", "三体", "刘慈欣", 36, 0).copy(star = Star.RAINBOW),
            book("3", "A Tale of Two Cities: A Story of the French Revolution", "Charles Dickens", 45, 17),
            book("4", "活着", "余华", 10, 10).copy(star = Star.GOLD),
        )

        private val Text = ChapterText.of(
            listOf(
                "那是最美好的时代，那是最糟糕的时代；那是智慧的年头，那是愚昧的年头。",
                "那是信仰的时期，那是怀疑的时期；那是光明的季节，那是黑暗的季节。那是希望的春天，那是失望的冬天。",
                "我们拥有一切，我们一无所有；我们全都在直奔天堂，我们全都在直奔相反的方向。",
                "简而言之，那时跟现在非常相像，某些最喧嚣的权威坚持要用形容词的最高级来形容它。",
                "说它好，是最高级的；说它不好，也是最高级的。",
                "英格兰宝座上有一个大下巴的国王和一个容貌平庸的王后；法兰西宝座上有一个大下巴的国王和一个容貌姣好的王后。",
            )
        )

        val ReaderFixture = ReaderUiState(
            bookTitle = "双城记",
            chapter = Chapter("c1", "b1", "第一章 时代", 0, Text, Text.group(150)),
            reader = ReaderState(sentence = 4, playing = true),
            isLoading = false,
        )
    }
}
