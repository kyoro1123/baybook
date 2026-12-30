package app.baybook.ui.design

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import app.baybook.ui.theme.BaybookTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SizeSliderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `dragged, touched, or a step at a time, and never past an end`() {
        var size by mutableStateOf(17)
        compose.setContent { BaybookTheme(dark = true) { SizeSlider(size, 13..28, { size = it }, label = "size") } }
        val line = compose.onNodeWithContentDescription("size")
        val letters = compose.onAllNodesWithText("A", useUnmergedTree = true)
        fun expect(wanted: Int) {
            compose.waitForIdle()
            assertEquals(wanted, size)
        }

        letters[1].performClick()
        expect(18)
        letters[0].performClick()
        expect(17)

        line.performTouchInput { click(Offset(right - 1f, centerY)) }
        expect(28)
        letters[1].performClick()
        expect(28)
        line.performTouchInput { swipeLeft() }
        expect(13)
        letters[0].performClick()
        expect(13)
        line.performTouchInput { swipeRight() }
        expect(28)
    }
}
