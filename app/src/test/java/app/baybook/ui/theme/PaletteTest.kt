package app.baybook.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.baybook.ui.design.ThickGlass
import kotlin.math.abs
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
        for ((word, fill) in listOf(colours.Chosen to colours.ChosenFill, Color.White to colours.DestructiveFill)) {
            val ratio = contrast(word, fill.compositeOver(surface))
            assertTrue("$where: $ratio", ratio >= 4.5)
        }
    }

    @Test
    fun `a switch that is on can be seen on every surface`() = everySurface { colours, surface, where ->
        val ratio = contrast(colours.Working, surface)
        assertTrue("$where: $ratio", ratio >= 3.0)
    }

    @Test
    fun `every word on a sheet can be read over a white cover and a black one`() {
        for (colours in themes) for (cover in listOf(Color.White, Color.Black)) {
            val sheet = colours.sheetOver(cover)
            val words = with(colours) { listOf(Label, SecondaryLabel, Accent, Destructive) }.map { contrast(it, sheet) } +
                contrast(colours.Chosen, colours.ChosenFill.compositeOver(sheet))
            assertTrue("dark=${colours.isDark}, $cover: $words", words.all { it >= 4.5 })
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
            check(colours, colours.Background, "page, dark=${colours.isDark}")
            check(colours, colours.Glass, "glass, dark=${colours.isDark}")
        }
    }

    /** What `through` in the glass's shader makes of [cover] behind a sheet. */
    private fun Colours.sheetOver(cover: Color): Color {
        val light = luma(cover) - luma(Background)
        val seen = ThickGlass.light * light / (1 + ThickGlass.squeeze * abs(light))
        fun channel(of: (Color) -> Float) =
            (of(Glass) + seen + ThickGlass.colour * (of(cover) - of(Background) - light)).coerceIn(0f, 1f)
        return Color(channel(Color::red), channel(Color::green), channel(Color::blue))
    }

    private fun luma(colour: Color) = 0.299f * colour.red + 0.587f * colour.green + 0.114f * colour.blue

    private fun contrast(over: Color, surface: Color): Double {
        val a = over.compositeOver(surface).luminance() + 0.05
        val b = surface.luminance() + 0.05
        return (maxOf(a, b) / minOf(a, b)).toDouble()
    }
}
