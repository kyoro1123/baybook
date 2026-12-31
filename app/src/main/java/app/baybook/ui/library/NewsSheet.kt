package app.baybook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.data.update.UpdateStore
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.PillButton
import app.baybook.ui.theme.Palette

/** What changed in this version, shown once, set out as a changelog. */
@Composable
fun NewsSheet(onDismiss: () -> Unit) {
    GlassSheet(onDismiss, title = stringResource(R.string.news_title)) { NewsList(onDone = ::close) }
}

/** The sheet's contents, apart from the sheet, so they can be rendered without a device. */
@Composable
fun NewsList(onDone: () -> Unit) {
    Column(Modifier.padding(horizontal = PageInset).padding(top = 20.dp, bottom = 12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Change(stringResource(R.string.news_free), stringResource(R.string.news_free_points, UpdateStore.HOME))
            Change(stringResource(R.string.news_voice), stringResource(R.string.news_voice_points))
            Change(stringResource(R.string.news_saved), stringResource(R.string.news_saved_points))
            Change(stringResource(R.string.news_books), stringResource(R.string.news_books_points))
            Change(stringResource(R.string.news_npu), stringResource(R.string.news_npu_points))
        }
        PillButton(stringResource(R.string.got_it), onDone, Modifier.padding(top = 28.dp).fillMaxWidth())
    }
}

/** One change and its points, a line each. */
@Composable
private fun Change(name: String, points: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        points.lines().forEach { point ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel)
                Text(point, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel)
            }
        }
    }
}
