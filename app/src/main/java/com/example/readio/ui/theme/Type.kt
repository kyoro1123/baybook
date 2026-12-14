package com.example.readio.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Apple's text styles, mapped onto Material's slots.
 *
 * The system sans everywhere: Android has no San Francisco to borrow, and its CJK serif
 * ships on almost no device, so the page earns its character from size, weight and
 * leading rather than from a face. What Apple's scale contributes is the discipline —
 * eleven named sizes, each with one job, and weight doing the work colour does
 * elsewhere.
 *
 *   displaySmall   Large Title   34 bold      screen titles in the scroll
 *   headlineMedium Title 1       28 bold
 *   headlineSmall  Title 2       22 bold      a book's title on its page
 *   titleLarge     Title 3       20 semibold  sheet titles
 *   titleMedium    Headline      17 semibold  row titles, bar titles
 *   bodyLarge      Body          17           prose
 *   bodyMedium     Callout       16
 *   titleSmall     Subheadline   15 semibold
 *   bodySmall      Footnote      13           secondary lines, captions under rows
 *   labelLarge     Button        17 semibold
 *   labelMedium    Caption 1     12
 *   labelSmall     Caption 2     11
 */
private val Face = FontFamily.SansSerif

val Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Bold,
        fontSize = 34.sp, lineHeight = 41.sp, letterSpacing = 0.2.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Bold,
        fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = 0.2.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Bold,
        fontSize = 22.sp, lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Normal,
        fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.1).sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Face, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.1.sp,
    ),
)
