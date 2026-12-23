package app.baybook.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/**
 * One look: a warm brown page at night, and liquid glass over it.
 *
 * Chosen for reading for an hour in the dark rather than for show:
 *  - Dark brown ground (#1C1713) and cream text (#E3D7C3), about 12:1. Pure white on pure
 *    black is 21:1, and at that contrast strokes halate — bloom into the black and swim
 *    after a few minutes, worse with astigmatism; 12:1 is still far above the 7:1 that
 *    comfortable reading needs.
 *  - Warm rather than grey: of ten backgrounds tested for reading speed (Rello & Bigham,
 *    2017) the warm ones beat the cool ones. That was dark text on light, so here it is a
 *    reason for the hue, not a promise about speed.
 *  - Hierarchy by opacity of that one text colour, never by hue.
 *  - One amber accent, for things that can be pressed and nothing else.
 */
object Palette {
    val Background = Color(0xFF1C1713)

    /** Solid surfaces a step above the ground, for Material's own parts. */
    val Elevated = Color(0xFF26201B)
    val ElevatedHigh = Color(0xFF302923)
    val ElevatedHighest = Color(0xFF3B332C)

    val Label = Color(0xFFE3D7C3)
    val SecondaryLabel = Color(0xADE3D7C3)
    val TertiaryLabel = Color(0x66E3D7C3)

    val Separator = Color(0x1FE3D7C3)
    /** Fills for controls: a progress track, a disabled button. */
    val SecondaryFill = Color(0x26E3D7C3)
    val TertiaryFill = Color(0x14E3D7C3)
    /** What a segmented control's glass slides in: cut into the surface, so darker than it. */
    val Groove = Color(0x4D000000)

    /** The one accent. Interactive things only — never decoration. */
    val Accent = Color(0xFFE5A55D)
    /**
     * The translation card's glass, and nothing else: warmed with the accent and laid on
     * thicker. Set apart by hue, not by brightness — a light card glared on a dark page.
     */
    val AmberGlassTint = Color(0xC7452F18)
    val AmberGlassFallback = Color(0xF2452F18)
    /** Text and glyphs on a filled accent: amber is light, so it carries dark type. */
    val OnAccent = Color(0xFF1A1206)
    val Destructive = Color(0xFFFF6961)
    val Caution = Color(0xFFFFD25F)

    /** Laid over the page inside glass, to keep the words on the glass readable. */
    val GlassTint = Color(0x731C1713)
    val ThickGlassTint = Color(0xC724201B)
    /** The light on the glass, along its edges and faintly through it: a lamp, not daylight. */
    val Light = Color(0xFFFFF1DC)
    /** Where there is no lens (Android 12 and below), a near-opaque pane instead. */
    val GlassFallback = Color(0xF2241E19)
}

private val GlassScheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    primaryContainer = Color(0xFF3A2A16),
    onPrimaryContainer = Color(0xFFF6DDBC),
    secondary = Palette.SecondaryLabel,
    onSecondary = Color.Black,
    secondaryContainer = Palette.ElevatedHigh,
    onSecondaryContainer = Palette.Label,
    tertiary = Palette.Caution,
    background = Palette.Background,
    onBackground = Palette.Label,
    surface = Palette.Elevated,
    onSurface = Palette.Label,
    surfaceVariant = Palette.ElevatedHigh,
    onSurfaceVariant = Palette.SecondaryLabel,
    surfaceContainerLowest = Palette.Background,
    surfaceContainerLow = Palette.Elevated,
    surfaceContainer = Palette.Elevated,
    surfaceContainerHigh = Palette.ElevatedHigh,
    surfaceContainerHighest = Palette.ElevatedHighest,
    inverseSurface = Palette.Label,
    inverseOnSurface = Palette.Background,
    outline = Palette.Separator,
    outlineVariant = Palette.ElevatedHighest,
    error = Palette.Destructive,
    onError = Color.Black,
    scrim = Color.Black,
)

@Composable
fun BaybookTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GlassScheme, typography = Typography) {
        // Text outside a Material Surface takes LocalContentColor, which defaults to
        // black. Nothing in this app sits on a Surface — it sits on glass — so the
        // default is set here, once, rather than on every Text.
        CompositionLocalProvider(LocalContentColor provides Palette.Label, content = content)
    }
}
