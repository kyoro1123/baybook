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
 * Chosen for reading at night rather than for show:
 *  - True black ground. On OLED it is off, so the page has no glow of its own.
 *  - Warm off-white text, not pure white. Pure white on pure black halates — strokes
 *    bloom and swim after a few minutes — and a slight warmth is easier late at night.
 *  - Hierarchy by opacity of that one text colour, never by hue.
 *  - One warm amber accent, for things that can be pressed and nothing else. Blue is the
 *    harshest light to read by in the dark; amber sits with the text instead of over it.
 *
 * Glass is neutral and dark — a light blur, darkened, so the text under it still shows as
 * soft shapes — with no coloured light behind it and no edge highlights. See [com.example.readio.ui.design.GlassStyle].
 */
object Palette {
    val Background = Color(0xFF000000)

    /** Solid surfaces on black: grouped rows, cards that scroll with the content. */
    val Elevated = Color(0xFF141415)
    val ElevatedHigh = Color(0xFF1E1E20)
    val ElevatedHighest = Color(0xFF2A2A2C)

    val Label = Color(0xFFEBE8E3)
    val SecondaryLabel = Color(0x9EEBE8E3)
    val TertiaryLabel = Color(0x5CEBE8E3)
    val QuaternaryLabel = Color(0x2EEBE8E3)

    val Separator = Color(0x1FFFFFFF)
    /** Fills for controls: a segmented track, a stepper, a filled round button. */
    val Fill = Color(0x38FFFFFF)
    val SecondaryFill = Color(0x1FFFFFFF)
    val TertiaryFill = Color(0x14FFFFFF)

    /** The one accent. Interactive things only — never decoration. */
    val Accent = Color(0xFFE5A55D)
    /** Text and glyphs on a filled accent: amber is light, so it carries dark type. */
    val OnAccent = Color(0xFF1A1206)
    val Destructive = Color(0xFFFF6961)
    val Positive = Color(0xFF4CD07D)
    val Caution = Color(0xFFFFD25F)

    /** Glass tint: what the blur is darkened toward. Light enough that the text beneath shows. */
    val GlassTint = Color(0x40000000)
    /** Where blur is unavailable (Android 11 and below), a near-opaque pane instead. */
    val GlassFallback = Color(0xF20E0E0F)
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
