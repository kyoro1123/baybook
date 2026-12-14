package com.example.readio.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * One look: black glass.
 *
 * The values are Apple's dark-mode system colours, used as a vocabulary rather than
 * imitated by eye — label, secondary label, separator, grouped background — because that
 * palette has already solved the problems a reading app has at night: text that is
 * bright without glaring, hierarchy without hue, and a single accent that means "you can
 * press this" and nothing else.
 *
 * Panes are not grey boxes on black. They are frosted: whatever scrolls beneath them is
 * blurred and darkened, so a bar or a card reads as a layer above the page without a
 * border having to say so. See [com.example.readio.ui.design.GlassStyle].
 */
object Palette {
    val Background = Color(0xFF000000)

    /** Grouped content on black: rows in settings, the book detail card. */
    val Elevated = Color(0xFF1C1C1E)
    val ElevatedHigh = Color(0xFF2C2C2E)
    val ElevatedHighest = Color(0xFF3A3A3C)

    val Label = Color(0xFFFFFFFF)
    val SecondaryLabel = Color(0x99EBEBF5)
    val TertiaryLabel = Color(0x4DEBEBF5)
    val QuaternaryLabel = Color(0x2EEBEBF5)

    val Separator = Color(0x99545458)
    /** Fills for controls sitting on glass: a segmented track, a stepper's buttons. */
    val Fill = Color(0x5C787880)
    val SecondaryFill = Color(0x52787880)
    val TertiaryFill = Color(0x3D767680)

    /** The one accent. Interactive things only — never decoration. */
    val Accent = Color(0xFF0A84FF)
    val Destructive = Color(0xFFFF453A)
    val Positive = Color(0xFF30D158)
    val Caution = Color(0xFFFF9F0A)

    /** Glass tint: what the blur is darkened toward. */
    val GlassTint = Color(0x8C161618)
    /** Where blur is unavailable (Android 11 and below), a near-opaque pane instead. */
    val GlassFallback = Color(0xF21C1C1E)
    /** The hairline that catches light along a pane's edge. */
    val GlassEdge = Color(0x24FFFFFF)
}

private val GlassScheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B3A6B),
    onPrimaryContainer = Color(0xFFD6E8FF),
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
    onError = Color.White,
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
