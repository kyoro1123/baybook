package com.example.readio.ui.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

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
    corner: Dp = 8.dp,
    elevation: Dp = 10.dp,
) {
    val bitmap by produceState<ImageBitmap?>(CoverCache.peek(path), path) {
        if (value == null && path != null) value = CoverCache.load(path)?.image
    }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .shadow(elevation, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .border(0.5.dp, Color(0x1FFFFFFF), shape),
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

/**
 * The colour of a cover, for the light in the room around it. Null until decoded, or
 * when there is no cover — the caller falls back to the default light.
 */
@Composable
fun rememberCoverTint(title: String, path: String?): Color? {
    // A book with no artwork is lit by the colour its generated cover uses, so the
    // shelf and the reader agree about what colour this book is.
    val initial = CoverCache.peekTint(path) ?: if (path == null) generatedColours(title).first else null
    val tint by produceState(initial, path, title) {
        if (path != null) CoverCache.load(path)?.tint?.let { value = it }
    }
    return tint
}

private object CoverCache {
    class Entry(val image: ImageBitmap, val tint: Color)

    private val entries = ConcurrentHashMap<String, Entry>()

    fun peek(path: String?): ImageBitmap? = path?.let { entries[it]?.image }
    fun peekTint(path: String?): Color? = path?.let { entries[it]?.tint }

    /**
     * Decoded once, downsampled to what a cover is ever drawn at. A full-resolution
     * cover is several megabytes of pixels for a thumbnail.
     */
    suspend fun load(path: String): Entry? = entries[path] ?: withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= TARGET_WIDTH) sample *= 2
            val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@runCatching null
            Entry(bitmap.asImageBitmap(), dominant(bitmap)).also { entries[path] = it }
        }.getOrNull()
    }

    /**
     * The average colour, then pushed toward something that glows: averages of real
     * covers are mostly mud, and a muddy light makes the whole screen look dirty.
     */
    private fun dominant(bitmap: Bitmap): Color {
        val one = bitmap.scale(1, 1)[0, 0]
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(one, hsv)
        hsv[1] = (hsv[1] * 1.6f).coerceIn(0.35f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.55f, 0.9f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    const val TARGET_WIDTH = 360
}

/** Two stops of one hue, picked by the title so a book keeps its colour. */
private fun generatedColours(title: String): Pair<Color, Color> {
    val hue = ((title.hashCode().toLong() and 0xFFFFFFFFL) % 360L).toFloat()
    val top = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.62f)))
    val bottom = Color(android.graphics.Color.HSVToColor(floatArrayOf((hue + 24f) % 360f, 0.7f, 0.32f)))
    return top to bottom
}
