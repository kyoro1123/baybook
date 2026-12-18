package com.example.readio.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * One look: smoked black glass.
 *
 * Chosen for reading for an hour at night rather than for show:
 *  - Near-black, faintly warm ground (#141311) and warm light-grey text (#D9D4CB):
 *    about 12:1. Pure white on pure black is 21:1, and at that contrast strokes halate —
 *    bloom into the black and swim after a few minutes, worse with astigmatism. Material
 *    and APCA guidance both pull dark-mode text and ground toward grey for this reason;
 *    12:1 is still far above the 7:1 that comfortable reading needs.
 *  - Hierarchy by opacity of that one text colour, never by hue.
 *  - One warm amber accent, for things that can be pressed and nothing else. Blue is the
 *    harshest light to read by in the dark; amber sits with the text instead of over it.
 *
 * Glass is neutral and dark — a light blur, darkened, so the text under it still shows as
 * soft shapes — with no coloured light behind it and no edge highlights. See [com.example.readio.ui.design.GlassStyle].
 */
object Palette {
    val Background = Color(0xFF141311)

    /** Solid surfaces a step above the ground: grouped rows, cards that scroll with the content. */
    val Elevated = Color(0xFF1E1D1A)
    val ElevatedHigh = Color(0xFF282724)
    val ElevatedHighest = Color(0xFF33322E)

    val Label = Color(0xFFD9D4CB)
    val SecondaryLabel = Color(0xA3D9D4CB)
    val TertiaryLabel = Color(0x61D9D4CB)
    val QuaternaryLabel = Color(0x33D9D4CB)

    val Separator = Color(0x1FFFFFFF)
    /** Fills for controls: a segmented track, a stepper, a filled round button. */
    val Fill = Color(0x38FFFFFF)
    val SecondaryFill = Color(0x1FFFFFFF)
    val TertiaryFill = Color(0x14FFFFFF)

    /** The one accent. Interactive things only — never decoration. */
    val Accent = Color(0xFFE5A55D)
    /**
     * The translation card's glass, and nothing else: the same smoke with a little of the
     * accent mixed in (about a fifth), and laid on thicker. Set apart by hue, not by
     * brightness — a light card glared on a dark page at night — the way Material 3
     * marks a raised surface by tinting it with the theme colour. Thicker, because
     * what made the old card hard to read was the page showing through it.
     */
    val AmberGlassTint = Color(0xCC3A2D1F)
    val AmberGlassFallback = Color(0xF23A2D1F)
    val AmberGlassEdge = Color(0x40E5A55D)
    /** Text and glyphs on a filled accent: amber is light, so it carries dark type. */
    val OnAccent = Color(0xFF1A1206)
    val Destructive = Color(0xFFFF6961)
    val Positive = Color(0xFF4CD07D)
    val Caution = Color(0xFFFFD25F)

    /** Glass tint: what the blur is darkened toward. Light enough that the text beneath shows. */
    val GlassTint = Color(0x40000000)
    /** Where blur is unavailable (Android 11 and below), a near-opaque pane instead. */
    val GlassFallback = Color(0xF2181715)
    /** The one hairline glass gets, on the edge that meets the content. */
    val GlassEdge = Color(0x14FFFFFF)
    /** Laid over a control while a finger is on it. */
    val PressHighlight = Color(0x1FFFFFFF)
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
    surfaceContainerLow = Color(0xFF111113),
    surfaceContainer = Palette.Elevated,
    surfaceContainerHigh = Palette.ElevatedHigh,
    surfaceContainerHighest = Palette.ElevatedHighest,
    inverseSurface = Palette.Label,
    inverseOnSurface = Palette.Background,
    outline = Palette.Separator,
    outlineVariant = Color(0xFF38383A),
    error = Palette.Destructive,
    onError = Color.Black,
    scrim = Color.Black,
)

@Composable
fun ReadioTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GlassScheme, typography = Typography) {
        // Text outside a Material Surface takes LocalContentColor, which defaults to
        // black. Nothing in this app sits on a Surface — it sits on glass — so the
        // default is set here, once, rather than on every Text.
        CompositionLocalProvider(LocalContentColor provides Palette.Label, content = content)
    }
}
