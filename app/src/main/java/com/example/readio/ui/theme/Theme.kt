package com.example.readio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.readio.domain.model.ReadingTheme

// Warm neutrals rather than the stock Material purple: this is a reading surface, and
// the accent will come from the book cover once covers drive it.
private val Dark = darkColorScheme(
    primary = Color(0xFFD5A45E),
    onPrimary = Color(0xFF16140F),
    background = Color(0xFF141311),
    onBackground = Color(0xFFEDEAE4),
    surface = Color(0xFF141311),
    onSurface = Color(0xFFEDEAE4),
    surfaceVariant = Color(0xFF242220),
    onSurfaceVariant = Color(0xFF9B958C),
    outlineVariant = Color(0xFF2E2B28),
    error = Color(0xFFDE8B72),
)

private val Light = lightColorScheme(
    primary = Color(0xFF9A6B2F),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF8F4),
    onBackground = Color(0xFF1A1815),
    surface = Color(0xFFFAF8F4),
    onSurface = Color(0xFF1A1815),
    surfaceVariant = Color(0xFFEDEBE6),
    onSurfaceVariant = Color(0xFF6B655D),
    outlineVariant = Color(0xFFDEDAD2),
    error = Color(0xFFA8452C),
)

@Composable
fun ReadioTheme(
    readingTheme: ReadingTheme = ReadingTheme.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (readingTheme) {
        ReadingTheme.SYSTEM -> isSystemInDarkTheme()
        ReadingTheme.NIGHT -> true
    }
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = Typography,
        content = content
    )
}
