package app.baybook.ui.reader

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.Language
import app.baybook.domain.reader.ReaderState
import app.baybook.domain.text.ChapterText
import app.baybook.ui.theme.BaybookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a finger on the glass does to the page under it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-w393dp-h852dp-xxhdpi", application = Application::class)
class ReaderTouchTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val text = ChapterText.of(List(8) { "第${it}段。" + "那是最美好的时代，那是最糟糕的时代。".repeat(6) })
    private val chapter = Chapter("c", "b", "一", 0, text, text.group())
    private val state = ReaderUiState(bookTitle = "双城记", language = Language.ZH, chapter = chapter, reader = ReaderState(sentence = 0, playing = true), isLoading = false)
    private val tapped = mutableListOf<Int>()
    private val scrubbed = mutableListOf<Float>()

    private fun open() {
        compose.setContent {
            BaybookTheme(dark = true) {
                ReaderContent(
                    state = state, fontSize = 17, onBack = {}, onChapterOpen = {}, onModels = {}, onPlayPause = {},
                    onToggle = {}, onClose = {}, onTouchDown = {}, onTapChunk = { tapped += it }, onScrolledToChunk = {},
                    onScrub = { scrubbed += it }, onTouchUp = {}, onDismissError = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `a touch between the player's buttons does not reach the page under it`() {
        open()
        // Beside the play button, where a thumb that misses it lands.
        compose.onRoot().performTouchInput { val at = Offset(width * 0.40f, height * 0.93f); down(at); up() }
        compose.waitForIdle()
        assertEquals(emptyList<Int>(), tapped)
        compose.onRoot().performTouchInput { val at = Offset(width * 0.40f, height * 0.5f); down(at); up() }
        compose.waitForIdle()
        assertEquals(listOf(0), tapped)
    }

    @Test
    fun `the progress bar can be taken hold of from a little below it`() {
        open()
        val bar = compose.onNodeWithContentDescription("本章进度").getBoundsInRoot()
        assertEquals(48f, (bar.bottom - bar.top).value, 0.5f)
        compose.onRoot().performTouchInput {
            // Between the buttons, 25dp under the line, which is 20dp from the bar's top.
            down(Offset(width * 0.36f, (bar.top + 45.dp).toPx()))
            moveBy(Offset(60.dp.toPx(), 0f))
            up()
        }
        assertTrue(scrubbed.isNotEmpty())
    }
}
