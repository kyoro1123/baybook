package com.example.readio.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * One face, and the character comes from how it is set.
 *
 * Not the system serif, which was the obvious reach for a page that looks like paper
 * and is the wrong one here. Android's `serif` alias resolves to Noto Serif for Latin,
 * but Noto Serif CJK ships on almost no device — Chinese falls through to the sans in
 * the fallback chain. The result is a serif English word inside a sans Chinese
 * sentence, which is worse than either alone, and it varies by manufacturer besides.
 *
 * Even where a CJK serif exists it is the wrong choice at this size. A 宋体's
 * horizontal strokes are hairlines by design; on a phone they thin out to nothing.
 * Chinese screen reading settled on 黑体 for the same reason Latin screen reading
 * settled on sans, and the instinct that serif means "book" is a Latin instinct that
 * does not carry across.
 *
 * So: the system sans everywhere, and the page earns its voice from size, leading,
 * measure and colour instead — none of which depend on what a manufacturer happened to
 * bundle. The scale is a fourth (roughly 1.25) and weights are used sparingly; one step
 * of contrast is enough on a ground this soft.
 */
private val Face = FontFamily.SansSerif

val Typography = Typography(
    // ── Prose: the wheel, translations, anything actually read ────────────────
    displaySmall = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 27.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 27.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        // Generous, because this is the line a reader follows for an hour at a time.
        lineHeight = 28.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
    ),

    // ── Controls: smaller, tighter, and tracked out where they are set in caps ─
    titleSmall = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    // Section headings and other things set in caps need the extra tracking or they
    // read as a solid block rather than as words.
    labelSmall = TextStyle(
        fontFamily = Face,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 1.1.sp,
    ),
)
