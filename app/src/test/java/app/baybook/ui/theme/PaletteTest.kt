package app.baybook.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both themes stay readable on every surface, measured the way WCAG does. */
class PaletteTest {

    @Test
    fun `prose is easy to read, without glare, on every surface`() = everySurface { colours, surface, where ->
        val ratio = contrast(colours.Label, surface)
        assertTrue("$where: $ratio", ratio in 9.0..15.0)
    }

    @Test
    fun `lesser words, links and warnings can be read on every surface`() = everySurface { colours, surface, where ->
        for (colour in listOf(colours.SecondaryLabel, colours.Accent, colours.Destructive)) {
            val ratio = contrast(colour, surface)
            assertTrue("$where: $ratio", ratio >= 4.5)
        }
    }

    @Test
    fun `words in a capsule can be read on every surface`() = everySurface { colours, surface, where ->
        // What is chosen, and the alert's red button.
        for ((word, fill) in listOf(colours.Label to colours.SecondaryFill, colours.Destructive to colours.TertiaryFill)) {
            val ratio = contrast(word, fill.compositeOver(surface))
            assertTrue("$where: $ratio", ratio >= 4.5)
        }
    }

    @Test
    fun `the lamps can be seen on every surface`() = everySurface { colours, surface, where ->
        for (lamp in listOf(colours.Working, colours.Failing)) {
            val ratio = contrast(lamp, surface)
            assertTrue("$where: $ratio", ratio >= 3.0)
        }
    }

    /** Signs rather than words, so 3:1. */
    @Test
    fun `every star can be seen on every surface`() = everySurface { colours, surface, where ->
        for ((star, inks) in colours.Stars) for (ink in inks) {
            val ratio = contrast(ink, surface)
            assertTrue("$star, $where: $ratio", ratio >= 3.0)
        }
    }

    @Test
    fun `what floats is lighter than the page`() {
        for (colours in themes) {
            assertTrue(colours.Glass.luminance() > colours.Background.luminance())
        }
    }

    private val themes = listOf(DarkColours, LightColours)

    private fun everySurface(check: (Colours, Color, String) -> Unit) {
        for (colours in themes) {
            val panes = mapOf("glass" to colours.Glass)
            check(colours, colours.Background, "page, dark=${colours.isDark}")
            for ((name, pane) in panes) check(colours, pane, "$name, dark=${colours.isDark}")
        }
    }

    private fun contrast(over: Color, surface: Color): Double {
        val a = over.compositeOver(surface).luminance() + 0.05
        val b = surface.luminance() + 0.05
        return (maxOf(a, b) / minOf(a, b)).toDouble()
    }
}
