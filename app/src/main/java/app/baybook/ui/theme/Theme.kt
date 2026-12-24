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
    /** Over the page while a sheet or an alert is up. */
    val Scrim: Color,
    /** Bars and the player: light enough that the text beneath shows as soft shapes. */
    val Glass: Pane,
    /** Sheets and alerts, which hold lists: the page is light and shade behind them, never words. */
    val ThickGlass: Pane,
    /**
     * The translation and nothing else: the same glass with some of the accent mixed in.
     * Set apart by hue rather than brightness, as Material marks a raised surface.
     */
    val AmberGlass: Pane,
)

/** [tint] lies over the softened page; [edge] is the panel's outline and [glint] the light on it. */
@Immutable
class Pane(val tint: Color, val edge: Color, val glint: Color = edge) {
    /** Where there is no lens (Android 12): the same pane, near opaque. */
    val fallback: Color = tint.copy(alpha = 0.96f)
}

val DarkColours = Color(0xFFDDD8CF).let { label ->
    val light = Color(0xFFF4EFE6)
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
        Scrim = Color.Black.copy(alpha = 0.45f),
        Glass = Pane(Color(0xFF2B2926).copy(alpha = 0.62f), light.copy(alpha = 0.10f), light.copy(alpha = 0.42f)),
        ThickGlass = Pane(Color(0xFF262422).copy(alpha = 0.88f), light.copy(alpha = 0.10f), light.copy(alpha = 0.42f)),
        AmberGlass = Pane(Color(0xFF41321F).copy(alpha = 0.86f), amber.copy(alpha = 0.10f), amber.copy(alpha = 0.42f)),
    )
}

val LightColours = Color(0xFF2C2925).let { label ->
    val amber = Color(0xFF8A5510)
    // Clear glass: a white pane on paper is only a white card. The page shows through a thin
    // tint, and the glass is told by its rim and the shade under it, see `panel`.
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
        Scrim = Color.Black.copy(alpha = 0.28f),
        Glass = Pane(Color(0xFFFFFDF9).copy(alpha = 0.30f), label.copy(alpha = 0.07f), Color.White),
        ThickGlass = Pane(Color(0xFFFDFAF4).copy(alpha = 0.72f), label.copy(alpha = 0.10f), Color.White),
        AmberGlass = Pane(Color(0xFFF6DFB4).copy(alpha = 0.78f), amber.copy(alpha = 0.18f), Color.White),
    )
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
