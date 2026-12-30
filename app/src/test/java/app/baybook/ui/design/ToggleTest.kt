package app.baybook.ui.design

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
class ToggleTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `it goes where the finger takes it, however often it has changed`() {
        var on by mutableStateOf(true)
        compose.setContent { BaybookTheme(dark = true) { Toggle(on, { on = it }, label = "it") } }
        val toggle = compose.onNodeWithContentDescription("it")
        repeat(2) {
            toggle.performTouchInput { swipeLeft() }
            compose.waitForIdle()
            assertEquals(false, on)
            toggle.performClick()
            compose.waitForIdle()
            assertEquals(true, on)
        }
        // Already there: dragged further the same way it stays.
        toggle.performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(true, on)
    }
}
