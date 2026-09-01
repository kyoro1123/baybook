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
 * Day is parchment: a warm off-white that never reaches paper-white, with ink that
 * never reaches black. Pure white on a phone at arm's length is a lamp; aged paper is
 * what the eye expects under a reading light, and warm ink on it gives the gentlest
 * contrast that is still comfortably legible.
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
    primary = Color(0xFF3D6470),
    onPrimary = Color(0xFFF7F2E6),
    primaryContainer = Color(0xFFD9E4E4),
    onPrimaryContainer = Color(0xFF1F3B44),
    secondary = Color(0xFF6E6350),
    secondaryContainer = Color(0xFFE4DCC7),
    onSecondaryContainer = Color(0xFF3A342A),
    background = Color(0xFFF2EBDC),
    onBackground = Color(0xFF2E2A24),
    surface = Color(0xFFF2EBDC),
    onSurface = Color(0xFF2E2A24),
    surfaceVariant = Color(0xFFE7DFCB),
    onSurfaceVariant = Color(0xFF786F5F),
    outline = Color(0xFFAFA48A),
    outlineVariant = Color(0xFFDCD3BF),
    // Rubrication: the one colour a scribe reached for on parchment, and still the one
    // that reads as "stop" without shouting.
    error = Color(0xFF9C4A3C),
    onError = Color(0xFFF7F2E6),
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
