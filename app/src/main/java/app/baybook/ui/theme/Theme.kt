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
 *  - Dark is Nord, slate blue and snow; light is parchment and brown ink. One is as soft as
 *    the other: words stand at 11:1 on both pages.
 *  - A ground that is neither black nor white, and one text colour on it. Pure white on
 *    pure black is 21:1, where strokes bloom into the black; black on pure white glares.
 *    7:1 is what comfortable reading needs.
 *  - Hierarchy by opacity of that one text colour, never by hue.
 *  - What floats is lighter than the page, in the light as in the dark: nearer is lighter.
 *  - One accent, for things that can be pressed and nothing else: ice by night, a deep
 *    teal by day. What is chosen has its word in it, on a capsule of the same. Red is only for
 *    what destroys something: by day the accent was red as well, and "clear" read as a warning.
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
    /** The word that is chosen among several, on [ChosenFill]: the accent, where that can be read on it. */
    val Chosen: Color,
    val ChosenFill: Color,
    val Destructive: Color,
    /** Behind the white words of the button that destroys something. */
    val DestructiveFill: Color,
    /** A switch that is on: green, as everywhere. */
    val Working: Color,
    /** The knob on a switch, over either of its colours. */
    val Knob: Color,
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

/** Nord: nord0 for the page, nord6 for words, nord8 for what can be pressed. */
val DarkColours = Color(0xFFECEFF4).let { label ->
    Colours(
        isDark = true,
        Background = Color(0xFF2E3440),
        Label = label,
        SecondaryLabel = label.copy(alpha = 0.72f),
        TertiaryLabel = label.copy(alpha = 0.42f),
        Separator = label.copy(alpha = 0.14f),
        SecondaryFill = label.copy(alpha = 0.14f),
        TertiaryFill = label.copy(alpha = 0.08f),
        Accent = Color(0xFF88C0D0),
        Chosen = Color(0xFFB8DCE8),
        ChosenFill = Color(0xFF88C0D0).copy(alpha = 0.16f),
        // Nord's own red, lighter: as it is, it cannot be read on slate.
        Destructive = Color(0xFFF4ADB3),
        DestructiveFill = Color(0xFFB24C57),
        Working = Color(0xFF30D158),
        Knob = label,
        Scrim = Color.Black.copy(alpha = 0.45f),
        Stars = stars(0xFFF0655C, 0xFFEFC03F, 0xFF5CC98A, 0xFF5AA9F2, 0xFFA98BF5, 0xFFF48FC0),
    )
}

/** Parchment: near white it glared beside the slate of the dark theme. */
val LightColours = Color(0xFF3A322A).let { label ->
    Colours(
        isDark = false,
        Background = Color(0xFFF4ECD8),
        Label = label,
        SecondaryLabel = label.copy(alpha = 0.76f),
        TertiaryLabel = label.copy(alpha = 0.42f),
        Separator = label.copy(alpha = 0.13f),
        SecondaryFill = label.copy(alpha = 0.10f),
        TertiaryFill = label.copy(alpha = 0.06f),
        Accent = Color(0xFF1F6470),
        Chosen = Color(0xFF1A5662),
        ChosenFill = Color(0xFF1F6470).copy(alpha = 0.15f),
        Destructive = Color(0xFFAF3029),
        DestructiveFill = Color(0xFFAF3029),
        Working = Color(0xFF12983C),
        Knob = Color.White,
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
    onPrimary = Background,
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
