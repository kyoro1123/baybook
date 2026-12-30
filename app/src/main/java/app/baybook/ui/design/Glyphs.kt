package app.baybook.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The signs of saved speech, which Material has only in clashing weights: its download is a
 * solid block, its hourglass and bin are thin. Drawn here in one line, 1.7 dp thick at the
 * sizes they are shown at.
 *
 * How a chapter stands is one circle throughout, as large as [ProgressRing], so only what is
 * in it changes: an arrow, a clock, the progress, and filled in when it is done.
 */
object Glyphs {
    val Missing = line(1.7f, RING, "M12 7.8v8.2M8.6 12.7l3.4 3.4l3.4-3.4")
    val Waiting = line(1.7f, RING, "M12 7.5v4.7l3 1.8")
    val Done = ImageVector.Builder("Done", 24.dp, 24.dp, 24f, 24f).addPath(
        // The disc, less the tick.
        addPathNodes("M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20zM10 17l-5-5l1.41-1.41l3.59 3.58l7.59-7.59l1.41 1.42z"),
        pathFillType = PathFillType.EvenOdd,
        fill = SolidColor(Color.Black),
    ).build()

    val Save = line(KEY, TRAY, "M12 4v11.2M7.8 11.2l4.2 4.2l4.2-4.2")
    val SaveSeveral = line(KEY, TRAY, "M7.8 5.2l4.2 4.2l4.2-4.2M7.8 11l4.2 4.2l4.2-4.2")
    val Bin = line(
        KEY,
        "M5 6.5h14M9.5 6.2v-1.2a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1.2",
        "M6.7 6.5l.7 11.7a2 2 0 0 0 2 1.8h5.2a2 2 0 0 0 2-1.8l.7-11.7",
    )
}

/** For the glyphs shown at 22 dp rather than 24. */
private const val KEY = 1.85f
private const val RING = "M12 2.85a9.15 9.15 0 1 0 0 18.3a9.15 9.15 0 1 0 0-18.3z"
private const val TRAY = "M4.5 15.5v2.5a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-2.5"

/** Black only until it is tinted, as every icon is. */
private fun line(width: Float, vararg paths: String) = ImageVector.Builder("Line", 24.dp, 24.dp, 24f, 24f).apply {
    paths.forEach {
        addPath(
            addPathNodes(it),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()
