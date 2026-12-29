package app.baybook.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.baybook.R
import app.baybook.domain.model.Language

/**
 * Seven sizes, each with one job, on Apple's scale mapped onto Material's slots. The slots
 * not named here are not used.
 *
 *   displaySmall   34 bold      screen titles in the scroll
 *   headlineSmall  22 bold      the empty shelf
 *   titleLarge     20 semibold  sheet titles
 *   titleMedium    17 semibold  a title in a bar, an alert, a book's own sheet
 *   bodyLarge      17           rows, fields, messages
 *   labelLarge     17 semibold  the filled button
 *   titleSmall     15 semibold  a book's name on the shelf, the caption over a group
 *   bodyMedium     15           what is read or chosen beside a title: options, notices, hints
 *   bodySmall      13           second lines: progress, notes under groups
 *   labelSmall     12 medium    the word under an icon, and nothing longer
 *
 * Nothing is smaller than 12: a Chinese character packs a dozen strokes into the square a
 * Latin letter fills with two or three. Tracking is zero throughout, since Chinese is set
 * solid, and the tight tracking Apple gives its own face only crowds another.
 *
 * The system sans everywhere: Android has no San Francisco to borrow, and its CJK serif
 * ships on almost no device, so the page earns its character from size, weight and
 * leading rather than from a face.
 */
private val Face = FontFamily.SansSerif

/**
 * How prose is set — a book's page, a translation — decided by the language the text is
 * in, never by the screen it is on. The one place for it: an English translation of a
 * Chinese book reads exactly as an English book does. Labels, buttons and titles are
 * not prose and stay in [Typography].
 *
 * Leading is 1.6, inside the 1.6–1.8 usually advised for Chinese on a phone, and generous
 * for Latin.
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
 * English prose. Literata was drawn for Google Play Books to be read at length on a
 * phone: a book face, but with sturdy serifs and little
 * contrast between thick and thin, so it does not shimmer light-on-dark the way a
 * classic book face's hairlines do. One weight is all prose needs — emphasis on the page
 * is brightness, never bold. Chinese stays in the system sans: a song-style face's thin
 * horizontals blur on a dark page, and none small enough to ship reads better.
 * SIL Open Font License; the text ships in assets/licenses.
 */
private val ReadingSerif = FontFamily(Font(R.font.literata_regular))

/**
 * A translation, sized with the book but half as eagerly: whoever reads large needs it
 * larger too, while on the card a whole paragraph has to fit above the original.
 */
fun translationSize(bookSize: Int): TextUnit = ((17 + bookSize) / 2f).sp

private fun style(weight: FontWeight, size: Int, leading: Int) = TextStyle(
    fontFamily = Face, fontWeight = weight, fontSize = size.sp, lineHeight = leading.sp, letterSpacing = 0.sp,
)

val Typography = Typography(
    displaySmall = style(FontWeight.Bold, 34, 42),
    headlineSmall = style(FontWeight.Bold, 22, 28),
    titleLarge = style(FontWeight.SemiBold, 20, 26),
    titleMedium = style(FontWeight.SemiBold, 17, 24),
    bodyLarge = style(FontWeight.Normal, 17, 24),
    labelLarge = style(FontWeight.SemiBold, 17, 24),
    titleSmall = style(FontWeight.SemiBold, 15, 20),
    bodyMedium = style(FontWeight.Normal, 15, 21),
    bodySmall = style(FontWeight.Normal, 13, 18),
    labelSmall = style(FontWeight.Medium, 12, 16),
)
