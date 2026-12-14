package com.example.readio.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.readio.domain.model.Language
import com.example.readio.ui.design.GlassSheet
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.PillButton
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.theme.Palette

/**
 * Adding a voice, as its own surface.
 *
 * The order is the order the work happens in: name it, say what language it is, pick
 * the recording, then transcribe it — the transcript has to match the file, so the file
 * comes first.
 */
@Composable
fun VoiceUploadSheet(
    uploading: Boolean,
    onUpload: (name: String, language: Language, transcript: String, audio: Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(Language.ZH) }
    var transcript by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<Uri?>(null) }
    var filename by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked ->
        if (picked != null) {
            audio = picked
            // The name the reader recognises, not "document:1234".
            filename = context.contentResolver
                .query(picked, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?: picked.lastPathSegment.orEmpty()
        }
    }

    val ready = name.isNotBlank() && transcript.isNotBlank() && audio != null

    GlassSheet(onDismiss = onDismiss, title = "添加音色") {
        androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                "参考音频用 10–30 秒清晰的单人朗读，背景安静，文稿与音频逐字对应。这三点决定克隆效果的上限。",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.SecondaryLabel,
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Section(header = "名称") {
                PlainField(name, { name = it }, "比如：沉稳男声", singleLine = true)
            }

            Section(header = "录音语言") {
                SegmentedControl(
                    options = Language.entries.map { it.label },
                    selected = Language.entries.indexOf(language),
                    onSelect = { language = Language.entries[it] },
                    modifier = Modifier.padding(12.dp),
                )
            }

            Section(header = "参考音频") {
                ListRow(
                    title = if (filename.isEmpty()) "选择音频文件…" else filename,
                    titleColor = if (filename.isEmpty()) Palette.Accent else Palette.Label,
                    value = if (filename.isEmpty()) null else "更换",
                    onClick = { picker.launch("audio/*") },
                )
            }

            Section(header = "逐字文稿", footer = "写下音频里说的每一个字，包括语气词。") {
                PlainField(transcript, { transcript = it }, "音频里说的话", singleLine = false)
            }

            PillButton(
                "上传",
                onClick = { audio?.let { onUpload(name.trim(), language, transcript.trim(), it) } },
                enabled = ready,
                loading = uploading,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, placeholder: String, singleLine: Boolean) {
    Box(Modifier.fillMaxWidth().heightIn(min = if (singleLine) 52.dp else 120.dp).padding(16.dp)) {
        if (value.isEmpty()) {
            Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Palette.TertiaryLabel)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = singleLine,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Label),
            cursorBrush = SolidColor(Palette.Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
