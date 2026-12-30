package app.baybook.ui.design

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.baybook.domain.model.Star
import app.baybook.ui.theme.Palette
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A book's cover, or a cover made for it.
 *
 * A book without artwork gets a gradient chosen from its title — the same book always
 * gets the same colour, so it is recognisable on the shelf — with the title set on it,
 * the way a plain cloth binding carries its name. A lone initial in a square said
 * "missing image"; this says "book".
 */
@Composable
fun CoverArt(
    title: String,
    path: String?,
    modifier: Modifier = Modifier,
    /** Makes the cover, a glossy card to be tipped with a finger, a foil one. */
    star: Star? = null,
    /** The finger tips the card from the first touch, not only by sliding sideways. */
    grab: Boolean = false,
) {
    val bitmap by produceState(CoverCache.peek(path), path) {
        if (value == null && path != null) value = CoverCache.load(path)
    }
    val shape = RoundedCornerShape(8.dp)
    val foil = rememberFoilState()
    Box(
        modifier
            .tilt(foil, grab)
            .shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .foil(foil, star)
            .border(0.5.dp, Palette.Separator, shape),
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            val (top, bottom) = remember(title) { generatedColours(title) }
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))).padding(12.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
    }
}

private object CoverCache {
    /** By size in memory: a shelf of hundreds must not keep every cover it ever showed. */
    private val entries = object : LruCache<String, ImageBitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun peek(path: String?): ImageBitmap? = path?.let { entries[it] }

    /**
     * Decoded once, to [KEPT_WIDTH]: a full-resolution cover is several megabytes of pixels
     * for a thumbnail, and one narrower than its place on the shelf is blown up again, blurred.
     */
    suspend fun load(path: String): ImageBitmap? = entries[path] ?: withContext(Dispatchers.IO) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                val (width, height) = info.size.run { width to height }
                if (width > KEPT_WIDTH) decoder.setTargetSize(KEPT_WIDTH, (height * KEPT_WIDTH / width).coerceAtLeast(1))
            }.asImageBitmap().also { entries.put(path, it) }
        }.getOrNull()
    }

    /**
     * Drawn about 510 wide, two to a row at three pixels to the dp. Kept at nearly that, its
     * letters went soft from being scaled twice; from this much they stay sharp.
     */
    const val KEPT_WIDTH = 720
}

/**
 * Two stops of one muted hue, picked by the title so a book keeps its colour. Muted so a
 * shelf of them does not out-shout the page around it.
 */
private fun generatedColours(title: String): Pair<Color, Color> {
    val hue = ((title.hashCode().toLong() and 0xFFFFFFFFL) % 360L).toFloat()
    val top = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 0.32f, 0.42f)))
    val bottom = Color(AndroidColor.HSVToColor(floatArrayOf((hue + 24f) % 360f, 0.38f, 0.20f)))
    return top to bottom
}

/**
 * The cover made for a book without one, as an image file the system can show — in the
 * notification, on the lock screen, in the island — where nothing of ours draws. The
 * same gradient and title as [CoverArt], square because that is the shape those places
 * crop to. Written once per book and title; the system needs a picture, not a stand-in.
 */
fun generatedCoverFile(title: String, dir: File): File {
    val file = File(dir, "generated_${(title.hashCode().toLong() and 0xFFFFFFFFL)}_v1.png")
    if (file.exists()) return file
    val size = 360
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val (top, bottom) = generatedColours(title)
    canvas.drawPaint(Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, size.toFloat(), top.toArgb(), bottom.toArgb(), Shader.TileMode.CLAMP,
        )
    })
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.White.copy(alpha = 0.92f).toArgb()
        textSize = 46f
        typeface = Typeface.DEFAULT_BOLD
    }
    val inset = 32
    val layout = StaticLayout.Builder
        .obtain(title, 0, title.length, paint, size - 2 * inset)
        .setMaxLines(4)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
    canvas.translate(inset.toFloat(), inset.toFloat())
    layout.draw(canvas)
    dir.mkdirs()
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return file
}
