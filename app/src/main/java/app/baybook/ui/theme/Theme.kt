package app.baybook.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.baybook.domain.model.Star

/**
 * The app's colours, in the dark and in the light: one set of roles, two sets of values.
 *
 * Both are made the same way, for reading for an hour:
 *  - A warm ground that is neither black nor white, and one warm text colour on it at
 *    about 13:1. Pure white on pure black is 21:1, where strokes bloom into the black;
 *    black on pure white glares. 7:1 is what comfortable reading needs.
 *  - Hierarchy by opacity of that one text colour, never by hue.
 *  - What floats is lighter than the page, in the light as in the dark: nearer is lighter.
 *  - One amber accent, for things that can be pressed and nothing else. By day it is a
 *    deep amber, since the light one cannot be read on paper.
 *
 * Every pairing is held to its contrast by `PaletteTest`; change a value there and see.
 */
@Immutable
class Colours(
    val isDark: Boolean,
    val Background: Color,
    val Label: Color,
    val SecondaryLabel: Color,
    val TertiaryLabel: Color,
    val Separator: Color,
    /** Fills for controls: a progress track, a disabled button, a notice on the page. */
    val SecondaryFill: Color,
    val TertiaryFill: Color,
    /** The one accent. Interactive things only — never decoration. */
    val Accent: Color,
    /** Text and glyphs on a filled accent. */
    val OnAccent: Color,
    val Destructive: Color,
    /** The lamp of something that is on and working; [Destructive] is the one of what is not. */
    val Working: Color,
    /** Over the page while a sheet or an alert is up. */
    val Scrim: Color,
    /** The marks a reader puts on books: one colour each, the rainbow several. */
    val Stars: Map<Star, List<Color>>,
) {
    /**
     * What the glass is over an empty page: the page's own colour, a shade nearer the light.
     * It has no colour of its own; the rest comes from what is behind it, see `panel`.
     */
    val Glass: Color = lerp(Background, Color.White, 0.05f)
}

val DarkColours = Color(0xFFDDD8CF).let { label ->
    val amber = Color(0xFFE5A55D)
    Colours(
        isDark = true,
        Background = Color(0xFF161513),
        Label = label,
        SecondaryLabel = label.copy(alpha = 0.66f),
        TertiaryLabel = label.copy(alpha = 0.38f),
        Separator = label.copy(alpha = 0.13f),
        SecondaryFill = label.copy(alpha = 0.14f),
        TertiaryFill = label.copy(alpha = 0.08f),
        Accent = amber,
        OnAccent = Color(0xFF1A1206),
        Destructive = Color(0xFFF0857B),
        Working = Color(0xFF5CC98A),
        Scrim = Color.Black.copy(alpha = 0.45f),
        Stars = stars(0xFFF0655C, 0xFFEFC03F, 0xFF5CC98A, 0xFF5AA9F2, 0xFFA98BF5, 0xFFF48FC0),
    )
}

val LightColours = Color(0xFF2C2925).let { label ->
    val amber = Color(0xFF8A5510)
    Colours(
        isDark = false,
        Background = Color(0xFFF5F1E9),
        Label = label,
        SecondaryLabel = label.copy(alpha = 0.72f),
        TertiaryLabel = label.copy(alpha = 0.42f),
        Separator = label.copy(alpha = 0.13f),
        SecondaryFill = label.copy(alpha = 0.12f),
        TertiaryFill = label.copy(alpha = 0.06f),
        Accent = amber,
        OnAccent = Color(0xFFFFF9EF),
        Destructive = Color(0xFFB0382E),
        Working = Color(0xFF23824C),
        Scrim = Color.Black.copy(alpha = 0.28f),
        Stars = stars(0xFFC93A32, 0xFFA87900, 0xFF23824C, 0xFF2468B8, 0xFF7048C8, 0xFFC23E84),
    )
}

/** In [Star]'s order; the rainbow is made of the rest. */
private fun stars(vararg colours: Long): Map<Star, List<Color>> {
    val each = colours.map { Color(it) }
    return Star.entries.associateWith { if (it == Star.RAINBOW) each else listOf(each[it.ordinal]) }
}

private val LocalColours = staticCompositionLocalOf { DarkColours }

/** The colours of the theme in force. */
val Palette: Colours
    @Composable @ReadOnlyComposable get() = LocalColours.current

/** What Material's own parts (the sheet, the text cursor, selection) take their colours from. */
private fun Colours.scheme() = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = Accent,
    onPrimary = OnAccent,
    background = Background,
    onBackground = Label,
    surface = Background,
    onSurface = Label,
    onSurfaceVariant = SecondaryLabel,
    error = Destructive,
)

@Composable
fun BaybookTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colours = if (dark) DarkColours else LightColours
    MaterialTheme(colorScheme = colours.scheme(), typography = Typography) {
        // Text outside a Material Surface takes LocalContentColor, which defaults to
        // black. Nothing in this app sits on a Surface — it sits on glass — so the
        // default is set here, once, rather than on every Text.
        CompositionLocalProvider(
            LocalColours provides colours,
            LocalContentColor provides colours.Label,
            content = content,
        )
    }
}
