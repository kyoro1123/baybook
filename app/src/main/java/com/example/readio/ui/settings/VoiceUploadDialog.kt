package com.example.readio.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val LANGUAGES = listOf("zh" to "中文", "en" to "English")

/**
 * Adding a voice, as its own surface.
 *
 * Four fields and a file picker is a task, not a setting, and it used to unfold inside
 * the settings scroll — pushing translation, appearance and storage far below the fold
 * and needing a 展开/收起 toggle of its own. A full-screen dialog rather than a route
 * because it belongs to the settings screen: finishing here refreshes that list.
 *
 * The order is the order the work happens in: name it, say what language it is, pick
 * the recording, then transcribe it — the transcript has to match the file, so the file
 * comes first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceUploadDialog(
    uploading: Boolean,
    onUpload: (name: String, language: String, transcript: String, audio: Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(LANGUAGES.first().first) }
    var transcript by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<Uri?>(null) }
    var filename by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked ->
        if (picked != null) {
            audio = picked
            filename = picked.lastPathSegment ?: picked.toString()
        }
    }

    val ready = name.isNotBlank() && transcript.isNotBlank() && audio != null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("添加音色") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "取消")
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { audio?.let { onUpload(name.trim(), language, transcript.trim(), it) } },
                            enabled = ready && !uploading,
                        ) {
                            if (uploading) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("上传")
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    "参考音频请用 10–30 秒的清晰单人朗读，背景安静，文稿需与音频逐字对应。" +
                        "这三点决定克隆效果的上限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("音色名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("参考语言", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        LANGUAGES.forEachIndexed { index, (code, label) ->
                            SegmentedButton(
                                // Selection is the segment's colour; Material's tick
                                // would slide in and push the label along with it.
                                icon = {},
                                selected = language == code,
                                onClick = { language = code },
                                shape = SegmentedButtonDefaults.itemShape(index, LANGUAGES.size),
                            ) { Text(label) }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { picker.launch("audio/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (filename.isEmpty()) "选择参考音频" else "已选：$filename")
                }

                OutlinedTextField(
                    value = transcript,
                    onValueChange = { transcript = it },
                    label = { Text("参考文字") },
                    supportingText = { Text("逐字写下音频里说的话") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
