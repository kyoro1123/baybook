package com.example.readio.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterIndex
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.reader.ReaderState
import com.example.readio.domain.text.ChapterText
import com.example.readio.data.model.ModelPack
import com.example.readio.data.model.PackState
import com.example.readio.ui.design.ButtonKind
import com.example.readio.ui.design.Feedback
import com.example.readio.ui.design.FeedbackTone
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.LocalBlurEnabled
import com.example.readio.ui.design.PillButton
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.design.Stepper
import com.example.readio.ui.library.LibraryContent
import com.example.readio.ui.reader.ReaderContent
import com.example.readio.ui.reader.ReaderUiState
import com.example.readio.ui.reader.TranslationState
import com.example.readio.ui.settings.SettingsContent
import com.example.readio.ui.theme.Palette
import com.example.readio.ui.theme.ReadioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Screens rendered on the JVM and written to `app/build/screenshots/`.
 *
 * Not a golden-image comparison: these exist so a change to the UI can be looked at —
 * by whoever is making it — before it reaches a phone. Blur is off (Robolectric cannot
 * render it), so glass shows its fallback tint; layout, type and colour are faithful.
 * In Chinese, the default; the `_en` shots show the same screens with English words.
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
            importing = false,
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
            importing = false,
            error = null,
            onImport = {}, onBookOpen = {}, onBookDetails = {}, onSettingsOpen = {}, onDismissError = {},
        )
    }

    @Test
    fun library_empty() = shoot("library_empty") {
        LibraryContent(
            books = emptyList(), importing = false, error = null, needsVoice = true,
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
    fun reader_translation() = shoot("reader_translation") {
        Reader(
            ReaderFixture.copy(
                reader = ReaderState(sentence = 4, translating = true),
                translation = TranslationState(
                    source = "…",
                    translated = "It was the best of times, it was the worst of times; it was the age of wisdom, it was the age of foolishness; it was the epoch of belief, it was the epoch of incredulity; it was the season of Light, it was the season of Darkness; it was the spring of hope, it was the winter of despair.",
                    loading = false,
                ),
            )
        )
    }

    @Test
    fun reader_no_voice() = shoot("reader_no_voice") {
        Reader(ReaderFixture.copy(needsVoice = true, reader = ReaderState(sentence = 0)))
    }

    @Test
    fun reader_error() = shoot("reader_error") {
        Reader(ReaderFixture.copy(reader = ReaderState(sentence = 4)), Feedback("朗读出错了，再点一次播放试试", FeedbackTone.Alarm))
    }

    @Test
    fun settings() = shoot("settings") { Settings(Language.ZH, "处理器 + 图形芯片") }

    @Test
    @Config(qualifiers = "+en")
    fun settings_en() = shoot("settings_en") { Settings(Language.EN, "CPU + GPU") }

    @Test
    @Config(qualifiers = "+en")
    fun reader_en() = shoot("reader_en") { Reader(ReaderFixture) }

    @Composable
    private fun Settings(language: Language, accelerator: String) {
        SettingsContent(
            appLanguage = language,
            onAppLanguage = {},
            packs = mapOf(ModelPack.SPEECH to PackState.Ready, ModelPack.TRANSLATION to PackState.Downloading(0.42f)),
            packBytes = mapOf(ModelPack.SPEECH to 859_852_832L, ModelPack.TRANSLATION to 1_348_432_160L),
            supported = true,
            cacheBytes = 312L * 1024 * 1024,
            accelerator = accelerator,
            version = "3.0 (abc1234)",
            onBack = {}, onDownload = {}, onClearCache = {},
        )
    }

    @Test
    fun components() = shoot("components") {
        GlassScaffold(topBar = {
            Column {
                GlassTopBar(title = "组件", subtitle = "样张", navigation = { BackButton {} })
                // Listening: the bar drawn in to the title alone.
                GlassTopBar(title = "魍魉之匣", subtitle = "第一章 · 8/163", navigation = { BackButton {} }, quiet = true)
            }
        }) { padding ->
            Column(Modifier.padding(padding)) {
                Section(header = "分段控件") {
                    SegmentedControl(listOf("中文", "English"), 0, {}, Modifier.padding(12.dp))
                }
                Section(header = "行", footer = "注释文字落在卡片下方。") {
                    ListRow("朗读模型", subtitle = "已就绪 · 820 MB")
                    RowDivider()
                    ListRow("字号", value = "17", trailing = { Stepper({}, {}, true, true) })
                    RowDivider()
                    ListRow("手动设置", chevron = true, onClick = {})
                    RowDivider()
                    ListRow("删除本书", titleColor = Palette.Destructive, onClick = {})
                }
                Box(Modifier.padding(16.dp)) { PillButton("下载", {}) }
                Box(Modifier.padding(horizontal = 16.dp)) { PillButton("导入 EPUB", {}, kind = ButtonKind.Tinted) }
            }
        }
    }

    @Composable
    private fun Reader(state: ReaderUiState, feedback: Feedback? = null) {
        ReaderContent(
            state = state, feedback = feedback, fontSize = 17,
            onBack = {}, onChapters = {}, onTypography = {}, onPlayback = {}, onModels = {},
            onPlayPause = {}, onToggleTranslation = {}, onTapText = { _, _ -> },
            onTouchDown = {}, onScrolledToChunk = {}, onScrub = {}, onTouchUp = {},
            onDismissFeedback = {},
        )
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalBlurEnabled provides false) {
                ReadioTheme { Box(Modifier.fillMaxSize()) { content() } }
            }
        }
        compose.waitForIdle()
        // Drawn straight from the view rather than through captureToImage, which waits
        // for a redraw signal Robolectric never sends.
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File(System.getProperty("readio.screenshots") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        fun book(id: String, title: String, author: String, chapters: Int, at: Int) = EpubBook(
            id = id, title = title, author = author, coverImagePath = null,
            chapters = List(chapters) { ChapterIndex("$id-$it", id, "第 ${it + 1} 章", "", it, 40) },
            importedAt = 0, language = Language.ZH, voiceId = "",
            lastChapterId = if (at > 0) "$id-${at - 1}" else null,
        )

        val Books = listOf(
            book("1", "月之珊瑚", "奈须蘑菇", 12, 3),
            book("2", "三体", "刘慈欣", 36, 0),
            book("3", "A Tale of Two Cities", "Charles Dickens", 45, 17),
            book("4", "活着", "余华", 10, 10),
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
            chapterTitle = "第一章 时代",
            chapter = Chapter("c1", "b1", "第一章 时代", 0, Text, Text.group(150)),
            reader = ReaderState(sentence = 4, playing = true),
            isLoading = false,
        )
    }
}
