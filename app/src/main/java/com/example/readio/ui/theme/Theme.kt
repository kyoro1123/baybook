package com.example.readio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.readio.domain.model.ReadingTheme

/**
 * Two grounds, each borrowed from something that already knows how to hold text for
 * hours.
 *
 * Day is parchment, measured against the one everybody has already read a book on:
 * Kindle's sepia is #FBF0D9 paper with #5F4B32 ink, about 7:1. The first attempt here
 * paired a darker ground with near-black ink and came out at 12:1 — the force of black
 * on white, which is exactly the glare a sepia mode exists to avoid. Lightening the
 * paper and warming the ink to brown lands at 8:1: still clear of AA, and no longer
 * shouting.
 *
 * Night is Nord. Its polar-night greys are blue-cold rather than neutral, which reads
 * as dimmed rather than as switched off, and the snow-storm greys it uses for text stop
 * short of white so nothing glares in a dark room.
 *
 * One hue carries the accent across both: parchment gets iron-gall ink that has
 * oxidised towards blue, night gets Nord's frost. The same colour at two lightnesses,
 * so the app does not change its personality when the sun goes down — only its light.
 */
private val Parchment = lightColorScheme(
    primary = Color(0xFF3A6670),
    onPrimary = Color(0xFFFAF4E6),
    primaryContainer = Color(0xFFDDE7E7),
    onPrimaryContainer = Color(0xFF20404A),
    secondary = Color(0xFF7C7160),
    // 1.13:1 against the page — a tint you notice only next to an untinted row, which
    // is all a selected row has to be.
    secondaryContainer = Color(0xFFEFE6D2),
    onSecondaryContainer = Color(0xFF4A4034),
    background = Color(0xFFFAF4E6),
    // Brown, not black. 8:1 against the page: clear of AA with room to spare, and close
    // to the 7:1 that a sepia mode has always settled on.
    onBackground = Color(0xFF544938),
    surface = Color(0xFFFAF4E6),
    onSurface = Color(0xFF544938),
    surfaceVariant = Color(0xFFF2EAD8),
    onSurfaceVariant = Color(0xFF726757),
    outline = Color(0xFFB8AE99),
    outlineVariant = Color(0xFFE0D6C2),
    // Rubrication: the one colour a scribe reached for on parchment, and still the one
    // that reads as "stop" without shouting.
    error = Color(0xFF96473A),
    onError = Color(0xFFFAF4E6),
)

private val Nord = darkColorScheme(
    primary = Color(0xFF88C0D0),
    onPrimary = Color(0xFF2E3440),
    primaryContainer = Color(0xFF3B4C57),
    onPrimaryContainer = Color(0xFFD8DEE9),
    secondary = Color(0xFF81A1C1),
    secondaryContainer = Color(0xFF3B4252),
    onSecondaryContainer = Color(0xFFE5E9F0),
    background = Color(0xFF2E3440),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF2E3440),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF3B4252),
    onSurfaceVariant = Color(0xFF97A1B2),
    outline = Color(0xFF4C566A),
    outlineVariant = Color(0xFF3B4252),
    error = Color(0xFFBF616A),
    onError = Color(0xFF2E3440),
)

@Composable
fun ReadioTheme(
    readingTheme: ReadingTheme = ReadingTheme.DAY,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (readingTheme == ReadingTheme.NIGHT) Nord else Parchment,
        typography = Typography,
        content = content,
    )
}
