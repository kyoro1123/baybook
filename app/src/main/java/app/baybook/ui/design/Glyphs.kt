package app.baybook.ui.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette

/** A sign on a grid of 24: a [line], a [solid] shape, or a shape rounded off by its own line. */
class Glyph(line: String? = null, solid: String? = null) {
    val line: Path? by lazy { line?.let(::parsed) }
    val solid: Path? by lazy { solid?.let(::parsed) }

    private fun parsed(path: String) = PathParser().parsePathString(path).toPath().apply { fillType = PathFillType.EvenOdd }
}

/**
 * Every sign in the app, from one family: Lucide's, and the few of saved speech drawn to
 * match. Solid only for what sounds (play, pause, stop), a star that is lit, and "done".
 *
 * How a chapter or a download stands is one circle throughout, as large as [ProgressRing],
 * so only what is in it changes: an arrow, a clock, the progress, and filled in when done.
 */
object Glyphs {
    val Back = Glyph("m15 18-6-6 6-6")
    val Onward = Glyph("m9 18 6-6-6-6")
    val Down = Glyph("m6 9 6 6 6-6")
    val Close = Glyph("M18 6 6 18M6 6l12 12")
    val Add = Glyph("M5 12h14M12 5v14")
    val Tick = Glyph("M20 6 9 17l-5-5")
    val Search = Glyph("m21 21-4.34-4.34M11 3a8 8 0 1 0 0 16a8 8 0 1 0 0-16z")
    val More = Glyph(solid = "M5 10.1a1.9 1.9 0 1 0 0 3.8a1.9 1.9 0 1 0 0-3.8zM12 10.1a1.9 1.9 0 1 0 0 3.8a1.9 1.9 0 1 0 0-3.8zM19 10.1a1.9 1.9 0 1 0 0 3.8a1.9 1.9 0 1 0 0-3.8z")
    val Swap = Glyph("m21 16-4 4-4-4M17 20V4M3 8l4-4 4 4M7 4v16")
    val Gear = Glyph(
        "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 " +
            "2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 " +
            "2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915" +
            "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z"
    )
    val Sliders = Glyph("M10 5H3M12 19H3M14 3v4M16 17v4M21 12h-9M21 19h-5M21 5h-7M8 10v4M8 12H3")
    val Languages = Glyph("M5 8l6 6M4 14l6-6 2-3M2 5h12M7 2h1M22 22l-5-10-5 10M14 18h6")
    val Book = Glyph(
        "M12 5v16M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0-1.999-2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0-4-2H4a2 2 0 0 0-2 2v12" +
            "a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2 5 5 0 0 1 4-2z"
    )
    val Star = Glyph(STAR)
    val StarLit = Glyph(STAR, solid = STAR)

    val Play = Glyph(solid = "M8 6.82v10.36c0 .79.87 1.27 1.54.84l8.14-5.18c.62-.39.62-1.29 0-1.69L9.54 5.98C8.87 5.55 8 6.03 8 6.82z")
    val Pause = Glyph(
        solid = "M8 19c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2v10c0 1.1.9 2 2 2zM14 7v10c0 1.1.9 2 2 2s2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2z"
    )
    val Stop = Glyph(solid = "M8 6h8c1.1 0 2 .9 2 2v8c0 1.1-.9 2-2 2H8c-1.1 0-2-.9-2-2V8c0-1.1.9-2 2-2z")

    val Missing = Glyph("${RING}M12 7.8v8.2M8.6 12.7l3.4 3.4l3.4-3.4")
    val Waiting = Glyph("${RING}M12 7.5v4.7l3 1.8")
    /** The disc, less the tick. */
    val Done = Glyph(solid = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20zM10 17l-5-5l1.41-1.41l3.59 3.58l7.59-7.59l1.41 1.42z")

    val Save = Glyph("${TRAY}M12 4v11.2M7.8 11.2l4.2 4.2l4.2-4.2")
    val SaveSeveral = Glyph("${TRAY}M7.8 5.2l4.2 4.2l4.2-4.2M7.8 11l4.2 4.2l4.2-4.2")
    val Bin = Glyph(
        "M5 6.5h14M9.5 6.2v-1.2a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1.2" +
            "M6.7 6.5l.7 11.7a2 2 0 0 0 2 1.8h5.2a2 2 0 0 0 2-1.8l.7-11.7"
    )
}

private const val RING = "M12 2.85a9.15 9.15 0 1 0 0 18.3a9.15 9.15 0 1 0 0-18.3z"
private const val TRAY = "M4.5 15.5v2.5a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-2.5"
private const val STAR =
    "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638" +
        "a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01" +
        "a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755" +
        "a2.12 2.12 0 0 0 1.597-1.16z"

/** As thick as [ProgressRing], at whatever size the glyph is shown: scaled with it, no two would match. */
val GlyphLine = 1.7.dp

@Composable
fun Glyph(
    glyph: Glyph,
    description: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    line: Dp = GlyphLine,
) {
    Spacer(
        modifier
            .size(size)
            .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })
            .drawBehind {
                val unit = this.size.width / 24f
                scale(unit, pivot = Offset.Zero) {
                    glyph.solid?.let { drawPath(it, tint) }
                    glyph.line?.let {
                        drawPath(it, tint, style = Stroke(line.toPx() / unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
    )
}

/** How a row's chapter or download stands: a circle as large as [ProgressRing], ending, as it is seen, where the row does. */
@Composable
fun Mark(glyph: Glyph, description: String?, tint: Color = Palette.SecondaryLabel) {
    Glyph(glyph, description, tint, Modifier.offset(x = 2.dp))
}
