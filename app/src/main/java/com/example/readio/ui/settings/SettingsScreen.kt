package com.example.readio.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.TranslationMode
import kotlin.math.roundToInt

/**
 * Global settings: the server, voices installed on it, how translation runs, and
 * storage. Anything about one book (its language and voice) lives on that book.
 *
 * Display and playback sliders sit here until the reader grows its own panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val server by viewModel.server.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val translation by viewModel.translation.collectAsStateWithLifecycle()
    val speechRate by viewModel.speechRate.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    val clearing by viewModel.clearing.collectAsStateWithLifecycle()

    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteVoice by remember { mutableStateOf<String?>(null) }

    if (confirmClear) {
        ConfirmDialog(
            title = "清除所有音频缓存？",
            body = "所有已缓存的章节音频将被删除，需要重新合成。阅读进度不受影响。",
            action = "清除",
            onConfirm = { confirmClear = false; viewModel.clearAllAudio() },
            onDismiss = { confirmClear = false },
        )
    }

    confirmDeleteVoice?.let { voiceId ->
        val name = voices.voices.firstOrNull { it.id == voiceId }?.displayName ?: voiceId
        ConfirmDialog(
            title = "删除音色？",
            body = "「$name」将从服务器删除，用它缓存过的章节音频也会一并清除，" +
                "相关书籍会回落到内置音色。",
            action = "删除",
            onConfirm = { confirmDeleteVoice = null; viewModel.deleteVoice(voiceId) },
            onDismiss = { confirmDeleteVoice = null },
        )
    }

    voices.error?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissVoiceError,
            title = { Text("操作失败") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissVoiceError) { Text("关闭") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            SectionTitle("朗读服务器")
            Text(
                "连接推理服务器后可以使用克隆音色。未连接时所有书都用内置音色朗读。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            CommitField("服务器地址", server.baseUrl, "http://192.168.x.x:8000") {
                viewModel.setServer(it, server.token)
            }
            CommitField("API Token（可选）", server.token, "留空表示无鉴权", secret = true) {
                viewModel.setServer(server.baseUrl, it)
            }

            HorizontalDivider()
            VoiceManagement(
                voices = voices,
                enabled = server.isConfigured,
                onFetch = viewModel::fetchVoices,
                onDelete = { confirmDeleteVoice = it },
                onUpload = viewModel::uploadVoice,
            )

            HorizontalDivider()
            SectionTitle("翻译")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TranslationMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = translation.mode == mode,
                        onClick = { viewModel.setTranslationMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, TranslationMode.entries.size)
                    ) { Text(mode.label) }
                }
            }
            Text(
                if (translation.mode == TranslationMode.ONLINE)
                    "更准，需要联网，文本会发送到火山引擎。"
                else
                    "完全在设备上完成，不联网、不外传。首次使用需下载约 15 MB 语言包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (translation.mode == TranslationMode.ONLINE) {
                CommitField("App ID", translation.appId, "火山引擎控制台 App ID") {
                    viewModel.setTranslationCredentials(it, translation.accessKey)
                }
                CommitField("Access Key", translation.accessKey, "Bearer Token", secret = true) {
                    viewModel.setTranslationCredentials(translation.appId, it)
                }
            }

            HorizontalDivider()
            SectionTitle("朗读与显示")
            Slider2("语速", "%.2f".format(speechRate).trimEnd('0').trimEnd('.') + "×",
                speechRate, 0.5f..2f, 5, { (it * 4).roundToInt() / 4f }, viewModel::setSpeechRate)
            Slider2("每段字数", "约 ${reading.chunkSize} 字",
                reading.chunkSize.toFloat(), 50f..300f, 24, { (it / 10).roundToInt() * 10f },
                { viewModel.setChunkSize(it.roundToInt()) })
            Slider2("字体大小", "${reading.fontSize}sp",
                reading.fontSize.toFloat(), 12f..24f, 11, { it.roundToInt().toFloat() },
                { viewModel.setFontSize(it.roundToInt()) })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("主题", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ReadingTheme.entries.forEachIndexed { index, theme ->
                        SegmentedButton(
                            selected = reading.readingTheme == theme,
                            onClick = { viewModel.setTheme(theme) },
                            shape = SegmentedButtonDefaults.itemShape(index, ReadingTheme.entries.size)
                        ) { Text(theme.label) }
                    }
                }
            }

            HorizontalDivider()
            SectionTitle("存储")
            OutlinedButton(
                onClick = { confirmClear = true },
                enabled = !clearing,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                if (clearing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("清除所有音频缓存")
            }
        }
    }
}

// ── Voice management ──────────────────────────────────────────────────────────

@Composable
private fun VoiceManagement(
    voices: VoiceListState,
    enabled: Boolean,
    onFetch: () -> Unit,
    onDelete: (String) -> Unit,
    onUpload: (String, String, String, Uri) -> Unit,
) {
    SectionTitle("音色管理")
    Text(
        "上传的音色可以在每本书里单独选用。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("已安装音色", style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = onFetch, enabled = enabled && !voices.loading) {
            if (voices.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("刷新")
        }
    }

    if (voices.voices.isEmpty()) {
        Text(
            if (enabled) "尚未获取，点击刷新" else "请先填写服务器地址",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        voices.voices.forEach { voice ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(voice.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDelete(voice.id) }) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除音色 ${voice.displayName}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    UploadVoice(enabled = enabled, uploading = voices.uploading, onUpload = onUpload)
}

@Composable
private fun UploadVoice(
    enabled: Boolean,
    uploading: Boolean,
    onUpload: (String, String, String, Uri) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("zh") }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var filename by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked ->
        if (picked != null) {
            uri = picked
            filename = picked.lastPathSegment ?: picked.toString()
        }
    }

    OutlinedButton(
        onClick = { expanded = !expanded },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    ) { Text(if (expanded) "收起" else "＋ 添加音色") }

    if (!expanded) return

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "参考音频请用 10–30 秒的清晰单人朗读，背景安静，文稿需与音频逐字对应。" +
                    "这三点决定克隆效果的上限。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("音色名称") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                UPLOAD_LANGUAGES.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = language == choice.first,
                        onClick = { language = choice.first },
                        shape = SegmentedButtonDefaults.itemShape(index, UPLOAD_LANGUAGES.size)
                    ) { Text(choice.second) }
                }
            }
            OutlinedTextField(
                value = transcript, onValueChange = { transcript = it },
                label = { Text("参考文字") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { picker.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
                Text(if (filename.isEmpty()) "选择音频文件" else "已选：$filename")
            }
            Button(
                onClick = {
                    val picked = uri ?: return@Button
                    onUpload(name, language, transcript, picked)
                    name = ""; transcript = ""; uri = null; filename = ""; expanded = false
                },
                enabled = !uploading && name.isNotBlank() && transcript.isNotBlank() && uri != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uploading) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("上传")
            }
        }
    }
}

private val UPLOAD_LANGUAGES = listOf("zh" to "中文", "en" to "English")

// ── Shared ────────────────────────────────────────────────────────────────────

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** Commits on focus loss; the stored value is the single source of truth. */
@Composable
private fun CommitField(
    label: String,
    value: String,
    placeholder: String,
    secret: Boolean = false,
    onCommit: (String) -> Unit,
) {
    var draft by remember(value) { mutableStateOf(value) }
    var revealed by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { state ->
                    if (hadFocus && !state.isFocused && draft != value) onCommit(draft)
                    hadFocus = state.isFocused
                },
            placeholder = { Text(placeholder) },
            singleLine = true,
            visualTransformation =
                if (!secret || revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = if (!secret) null else {
                {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (revealed) "隐藏" else "显示"
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun Slider2(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    snap: (Float) -> Float,
    onCommit: (Float) -> Unit,
) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = snap(it) },
            onValueChangeFinished = { onCommit(draft) },
            valueRange = range,
            steps = steps,
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(action, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
