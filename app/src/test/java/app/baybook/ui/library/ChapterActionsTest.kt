package app.baybook.ui.library

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import app.baybook.data.speech.Asked
import app.baybook.data.speech.Saving
import app.baybook.ui.design.GlassAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a tap on a chapter offers, and what each of the three does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChapterActionsTest {

    @get:Rule
    val compose = createComposeRule()

    private var saved: List<String>? = null
    private var removed: Set<String>? = null

    /** Thirty chapters, the fourth a picture, the tenth saved. */
    private val chapters = List(30) { SpeechRow("${it + 1}", "", it, when (it + 1) { 4 -> null; 10 -> 1f; else -> 0f }) }

    private fun actions(chapter: Int, saving: Saving? = null, chapters: List<SpeechRow> = this.chapters): List<GlassAction> {
        lateinit var actions: List<GlassAction>
        compose.setContent { actions = chapterActions(chapters, chapters[chapter - 1], saving, { saved = it }, { removed = it }) }
        compose.waitForIdle()
        return actions
    }

    @Test
    fun `ten from here are ten in a row, less what is there`() {
        actions(9)[1].onClick()
        assertEquals(listOf("9", "11", "12", "13", "14", "15", "16", "17", "18"), saved)
    }

    @Test
    fun `a chapter with nothing to say is not one of the ten`() {
        actions(1)[1].onClick()
        assertEquals(listOf("1", "2", "3", "5", "6", "7", "8", "9", "11"), saved)
    }

    @Test
    fun `at the end of the book there are fewer`() {
        actions(29)[1].onClick()
        assertEquals(listOf("29", "30"), saved)
    }

    @Test
    fun `not saved, it can be saved and not deleted`() =
        assertEquals(listOf(true, true, false), actions(9).map { it.enabled })

    @Test
    fun `saved, it can be deleted, or those after it saved`() {
        val actions = actions(10)
        assertEquals(listOf(false, true, true), actions.map { it.enabled })
        actions[2].onClick()
        assertEquals(setOf("10"), removed)
    }

    @Test
    fun `on its way, it can be called off, and what follows added`() {
        val actions = actions(9, Saving(listOf("9", "11").map { Asked("b", it) }))
        assertEquals(listOf(false, true, true), actions.map { it.enabled })
        actions[1].onClick()
        assertEquals(listOf("12", "13", "14", "15", "16", "17", "18"), saved)
    }

    @Test
    fun `paused, it can be gone on with`() =
        assertEquals(listOf(true, true, true), actions(9, Saving(listOf("9").map { Asked("b", it) }, paused = true)).map { it.enabled })
}
