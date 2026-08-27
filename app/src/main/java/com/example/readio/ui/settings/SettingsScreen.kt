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
import com.example.readio.domain.model.TranslationConfig
import kotlin.math.roundToInt

/**
 * Settings hold only what cannot be derived: server connection, translation
 * credentials, and storage. Display and playback parameters sit here temporarily —
 * P3 moves them into the player, where their effect is visible while adjusting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val tts by viewModel.tts.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val translation by viewModel.translation.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    val clearingAudio by viewModel.clearingAudio.collectAsStateWithLifecycle()

    var showClearDialog by remember { mutableStateOf(false) }
    var showDeleteVoiceDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        ConfirmDialog(
            title = "清除所有音频缓存？",
            body = "所有离线音频将被删除，下次播放需要重新合成。",
            confirmLabel = "清除",
            onConfirm = { showClearDialog = false; viewModel.clearAllAudio() },
            onDismiss = { showClearDialog = false },
        )
    }

    if (showDeleteVoiceDialog && tts.voiceId.isNotEmpty()) {
        val name = voices.voices.firstOrNull { it.id == tts.voiceId }?.displayName ?: tts.voiceId
        ConfirmDialog(
            title = "删除音色？",
            body = "「$name」将从服务器删除，此操作不可撤销。",
            confirmLabel = "删除",
            onConfirm = {
                showDeleteVoiceDialog = false
                viewModel.deleteVoice(tts.voiceId, tts.serverUrl, tts.serverToken)
            },
            onDismiss = { showDeleteVoiceDialog = false },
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
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            ServerSection(
                url = tts.serverUrl,
                token = tts.serverToken,
                voiceId = tts.voiceId,
                voices = voices,
                onServerChange = viewModel::setServer,
                onFetch = { viewModel.fetchVoices(tts.serverUrl, tts.serverToken) },
                onVoiceSelect = viewModel::setVoiceId,
                onVoiceDelete = { showDeleteVoiceDialog = true },
                onUpload = { name, lang, transcript, uri ->
                    viewModel.uploadVoice(name, lang, transcript, uri, tts.serverUrl, tts.serverToken)
                },
            )

            HorizontalDivider()
            SectionTitle("朗读速度")
            SliderRow(
                label = { "语速 — " + "%.2f".format(it).trimEnd('0').trimEnd('.') + "×" },
                value = tts.speechRate,
                range = 0.5f..2f,
                steps = 5,
                snap = { (it * 4).roundToInt() / 4f },
                onCommit = viewModel::setSpeechRate,
            )

            HorizontalDivider()
            TranslationSection(config = translation, onCommit = viewModel::setTranslationCredentials)

            HorizontalDivider()
            SectionTitle("阅读显示")
            SliderRow(
                label = { "每段字数 — 约 ${it.roundToInt()} 字" },
                value = reading.chunkSize.toFloat(),
                range = 50f..300f,
                steps = 4,
                snap = { (it / 50).roundToInt() * 50f },
                onCommit = { viewModel.setChunkSize(it.roundToInt()) },
            )
            SliderRow(
                label = { "字体大小 — ${it.roundToInt()}sp" },
                value = reading.fontSize.toFloat(),
                range = 12f..24f,
                steps = 11,
                snap = { it.roundToInt().toFloat() },
                onCommit = { viewModel.setFontSize(it.roundToInt()) },
            )
            SliderRow(
                label = { "行高 — " + "%.1f".format(it) + "×" },
                value = reading.lineHeightMultiplier,
                range = 1f..2f,
                steps = 9,
                snap = { (it * 10).roundToInt() / 10f },
                onCommit = viewModel::setLineHeight,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("背景主题", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ReadingTheme.entries.forEachIndexed { index, theme ->
                        SegmentedButton(
                            selected = reading.readingTheme == theme,
                            onClick = { viewModel.setReadingTheme(theme) },
                            shape = SegmentedButtonDefaults.itemShape(index, ReadingTheme.entries.size)
                        ) { Text(theme.label) }
                    }
                }
            }

            HorizontalDivider()
            SectionTitle("存储")
            OutlinedButton(
                onClick = { showClearDialog = true },
                enabled = !clearingAudio,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                if (clearingAudio) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("清除所有音频缓存")
            }
        }
    }
}

// ── Server + voices ───────────────────────────────────────────────────────────

@Composable
private fun ServerSection(
    url: String,
    token: String,
    voiceId: String,
    voices: VoiceListState,
    onServerChange: (String, String) -> Unit,
    onFetch: () -> Unit,
    onVoiceSelect: (String) -> Unit,
    onVoiceDelete: () -> Unit,
    onUpload: (String, String, String, Uri) -> Unit,
) {
    SectionTitle("朗读服务器")
    Text(
        "连接 readio-tts 推理服务器以使用克隆音色。未连接时使用系统内置音色。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    CommitField(
        label = "服务器地址",
        value = url,
        placeholder = "http://192.168.x.x:8000",
        onCommit = { onServerChange(it, token) },
    )
    CommitField(
        label = "API Token（可选）",
        value = token,
        placeholder = "留空表示无鉴权",
        secret = true,
        onCommit = { onServerChange(url, it) },
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("音色", style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = onFetch, enabled = !voices.loading && url.isNotBlank()) {
                if (voices.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("获取音色列表")
            }
        }

        VoiceRow(
            label = "系统内置音色",
            supporting = "即时 · 无需服务器",
            selected = voiceId.isBlank(),
            onSelect = { onVoiceSelect("") },
        )
        voices.voices.forEach { voice ->
            VoiceRow(
                label = voice.displayName,
                supporting = "高音质 · 需服务器",
                selected = voice.id == voiceId,
                onSelect = { onVoiceSelect(voice.id) },
                onDelete = if (voice.id == voiceId) onVoiceDelete else null,
            )
        }
    }

    UploadVoiceSection(enabled = url.isNotBlank(), uploading = voices.uploading, onUpload = onUpload)
}

@Composable
private fun VoiceRow(
    label: String,
    supporting: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除音色",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun UploadVoiceSection(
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
                value = name,
                onValueChange = { name = it },
                label = { Text("音色名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                LANGUAGE_CHOICES.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = language == choice.first,
                        onClick = { language = choice.first },
                        shape = SegmentedButtonDefaults.itemShape(index, LANGUAGE_CHOICES.size)
                    ) { Text(choice.second) }
                }
            }
            OutlinedTextField(
                value = transcript,
                onValueChange = { transcript = it },
                label = { Text("参考文字") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { picker.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
                Text(if (filename.isEmpty()) "选择音频文件" else "已选：$filename")
            }
            Button(
                onClick = {
                    val picked = uri ?: return@Button
                    onUpload(name, language, transcript, picked)
                    name = ""
                    transcript = ""
                    uri = null
                    filename = ""
                    expanded = false
                },
                enabled = !uploading && name.isNotBlank() && transcript.isNotBlank() && uri != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uploading) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("上传")
            }
        }
    }
}

private val LANGUAGE_CHOICES = listOf("zh" to "中文", "en" to "English")

// ── Translation ───────────────────────────────────────────────────────────────

@Composable
private fun TranslationSection(config: TranslationConfig, onCommit: (String, String) -> Unit) {
    SectionTitle("翻译")
    Text(
        "留空则使用设备本地翻译。填入火山引擎凭据可获得更好的翻译质量。翻译方向由书籍语言自动决定。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    CommitField(
        label = "App ID",
        value = config.appId,
        placeholder = "火山引擎控制台 App ID",
        onCommit = { onCommit(it, config.accessKey) },
    )
    CommitField(
        label = "Access Key",
        value = config.accessKey,
        placeholder = "Bearer Token",
        secret = true,
        onCommit = { onCommit(config.appId, it) },
    )
}

// ── Shared pieces ─────────────────────────────────────────────────────────────

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/**
 * Commits on focus loss rather than on every keystroke, and re-seeds only when the
 * stored value itself changes. There is no save button: the stored value is the
 * single source of truth, and nothing writes it back on navigation.
 */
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
private fun SliderRow(
    label: (Float) -> String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    snap: (Float) -> Float,
    onCommit: (Float) -> Unit,
) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label(draft), style = MaterialTheme.typography.labelLarge)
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
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
