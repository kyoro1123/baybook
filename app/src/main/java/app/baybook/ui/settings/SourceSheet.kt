package app.baybook.ui.settings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.data.model.ModelSource
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.theme.Palette

/** Where to download from: tap one and the sheet goes, the system does the rest. */
@Composable
fun SourceSheet(
    measure: suspend (ModelSource) -> Long,
    onPick: (ModelSource) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassSheet(onDismiss = onDismiss, title = stringResource(R.string.source_title)) {
        SourceList(measure) {
            onPick(it)
            close()
        }
    }
}

/**
 * The sheet's contents, apart from the sheet, so they can be rendered without a device.
 * [measure] gives bytes per second, 0 for a source that does not answer. A row can be
 * tapped before its figure is in, or in spite of it.
 */
@Composable
fun SourceList(measure: suspend (ModelSource) -> Long, onPick: (ModelSource) -> Unit) {
    Column(Modifier.padding(bottom = 20.dp)) {
        Section(footer = stringResource(R.string.source_footer)) {
            ModelSource.entries.forEachIndexed { index, source ->
                if (index > 0) RowDivider()
                val speed by produceState<Long?>(null, source) { value = measure(source) }
                ListRow(
                    title = stringResource(source.label),
                    trailing = {
                        Crossfade(speed, animationSpec = tween(MOTION_MS), label = "speed") { shown ->
                            Text(speedText(shown), style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel)
                        }
                    },
                    onClick = { onPick(source) },
                )
            }
        }
    }
}

@Composable
private fun speedText(bytesPerSecond: Long?): String = when (bytesPerSecond) {
    null -> stringResource(R.string.source_measuring)
    0L -> stringResource(R.string.source_unreachable)
    else -> stringResource(R.string.source_speed, bytesPerSecond / (1024f * 1024f))
}
