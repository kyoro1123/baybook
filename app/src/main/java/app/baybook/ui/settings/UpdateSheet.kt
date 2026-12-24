package app.baybook.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.data.update.AppUpdate
import app.baybook.data.update.UpdateDownload
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.TextAction
import app.baybook.ui.theme.Palette

/** A new version: where it comes from, where it goes, and the two ways to install it. */
@Composable
fun UpdateSheet(
    update: AppUpdate,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassSheet(onDismiss = onDismiss, title = stringResource(R.string.update_title, update.release.toString())) {
        UpdateDetails(update.download, onDownload, onInstall, onOpenFolder)
    }
}

/** The sheet's contents, apart from the sheet, so they can be rendered without a device. */
@Composable
fun UpdateDetails(
    download: UpdateDownload,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    Column(
        Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Said before the download as well as after: whether to begin depends on it.
        listOf(R.string.update_source, R.string.update_install, R.string.update_keeps).forEach {
            Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel)
        }
        AnimatedContent(
            targetState = download,
            contentKey = { it::class },
            transitionSpec = { fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS)) },
            modifier = Modifier.padding(top = 8.dp),
            label = "update",
        ) { shown ->
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (shown) {
                    UpdateDownload.None ->
                        PillButton(stringResource(R.string.download), onDownload, Modifier.fillMaxWidth())
                    is UpdateDownload.Running -> Row(
                        Modifier.heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            progress = { shown.fraction },
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Palette.Accent,
                            trackColor = Palette.SecondaryFill,
                        )
                        Text(
                            stringResource(R.string.update_downloading, (shown.fraction * 100).toInt()),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    UpdateDownload.Ready -> {
                        PillButton(stringResource(R.string.install), onInstall, Modifier.fillMaxWidth())
                        TextAction(stringResource(R.string.open_downloads), onOpenFolder)
                    }
                    UpdateDownload.Failed -> {
                        Text(
                            stringResource(R.string.update_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.Destructive,
                        )
                        PillButton(stringResource(R.string.retry), onDownload, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
