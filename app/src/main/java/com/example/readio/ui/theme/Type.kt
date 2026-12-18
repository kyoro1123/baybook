package com.example.readio.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import com.example.readio.R
import com.example.readio.domain.model.Language
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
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

/**
 * How prose is set — a book's page, a translation — decided by the language the text is
 * in, never by the screen it is on. The one place for it: an English translation of a
 * Chinese book reads exactly as an English book does. Labels, buttons and titles are
 * not prose and stay in [Typography].
 *
 * Tracking is zero: the UI styles carry the tight tracking Apple gives its own face at
 * small sizes, but Chinese is set solid by convention (the square already holds its own
 * space) and squeezed Latin tires the eye over a chapter. Leading is 1.6, inside the
 * 1.6–1.8 usually advised for Chinese on a phone, and generous for Latin.
 */
fun proseStyle(language: Language, size: TextUnit = 17.sp): TextStyle = TextStyle(
    fontFamily = when (language) {
        Language.EN -> ReadingSerif
        Language.ZH -> Face
    },
    fontWeight = FontWeight.Normal,
    fontSize = size,
    lineHeight = size * 1.6f,
    letterSpacing = 0.sp,
)

/**
 * English prose. Literata was drawn for Google Play
 * Books to be read at length on a phone: a book face, but with sturdy serifs and little
 * contrast between thick and thin, so it does not shimmer light-on-dark the way a
 * classic book face's hairlines do. One weight is all prose needs — emphasis on the page
 * is brightness, never bold. Chinese stays in the system sans: a song-style face's thin
 * horizontals blur on a dark page, and none small enough to ship reads better.
 * SIL Open Font License; the text ships in assets/licenses.
 */
private val ReadingSerif = FontFamily(Font(R.font.literata_regular))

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
