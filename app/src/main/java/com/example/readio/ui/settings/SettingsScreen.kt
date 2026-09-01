package com.example.readio.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import com.example.readio.ui.common.FeedbackTone
import com.example.readio.ui.common.FeedbackOverlay
import com.example.readio.ui.common.Feedback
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
import com.example.readio.domain.usecase.VoiceUsage

/**
 * Global settings: the server, voices installed on it, how translation runs, and
 * storage. Anything about one book (its language and voice) lives on that book.
 *
 * Speed, type size and chunk size are not here: they are adjusted from the reader,
 * where their effect is visible. The theme stays because the library uses it too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val server by viewModel.server.collectAsStateWithLifecycle()
    val translation by viewModel.translation.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    val clearing by viewModel.clearing.collectAsStateWithLifecycle()
    val discovery by viewModel.discovery.collectAsStateWithLifecycle()

    // The list is what the screen is for; making the reader press refresh to see it
    // reads as "my voices are gone".
    LaunchedEffect(server.baseUrl, server.token) {
        if (server.isConfigured) viewModel.fetchVoices()
    }

    var confirmClear by remember { mutableStateOf(false) }
    var addingVoice by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var confirmDeleteVoice by remember { mutableStateOf<String?>(null) }

    if (connecting) {
        PairingDialog(
            state = discovery,
            onScan = viewModel::findServers,
            onChoose = viewModel::choose,
            onPair = { url, code -> viewModel.pair(url, code) { connecting = false } },
            onDismiss = { connecting = false; viewModel.dismissDiscovery() },
        )
    }

    if (addingVoice) {
        VoiceUploadDialog(
            uploading = voices.uploading,
            onUpload = { name, language, transcript, audio ->
                viewModel.uploadVoice(name, language, transcript, audio) { addingVoice = false }
            },
            onDismiss = { addingVoice = false },
        )
    }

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
        // The cascade reaches the server and cannot be undone, so the dialog names what
        // is actually at stake rather than describing the shape of the damage.
        val usage by produceState<VoiceUsage?>(null, voiceId) { value = viewModel.voiceUsage(voiceId) }
        ConfirmDialog(
            title = "删除音色？",
            body = buildString {
                append("「$name」将从服务器删除，相关书籍回落到内置音色。")
                usage?.let {
                    if (it.bookTitles.isNotEmpty()) {
                        append("\n\n正在使用：${it.bookTitles.joinToString("、")}")
                    }
                    if (it.audioBytes > 0) {
                        append("\n将清除 ${it.audioBytes / (1024 * 1024)} MB 已缓存音频。")
                    }
                }
            },
            action = "删除",
            onConfirm = { confirmDeleteVoice = null; viewModel.deleteVoice(voiceId) },
            onDismiss = { confirmDeleteVoice = null },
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
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                SectionTitle("朗读服务器")
                // State first, then the one action. The address and token used to sit here
                // as fields, from before pairing existed — and they were the wrong things to
                // put in front of someone: nobody knows their server's address by heart, and
                // a forty-eight character token is not something to type on a phone. Pairing
                // supplies both. What is left to say is whether it worked.
                ServerStatus(
                    connected = server.isConfigured,
                    address = server.baseUrl,
                    onConnect = { connecting = true },
                )

                var manual by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { manual = !manual }) {
                    Text(
                        if (manual) "收起手动设置" else "手动设置",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (manual) {
                    // The way out when scanning cannot work — a router with client isolation
                    // on, or a server reached over a tunnel. Folded away because needing it
                    // is the exception, and an escape hatch on display looks like a step.
                    CommitField("服务器地址", server.baseUrl, "http://192.168.x.x:8090") {
                        viewModel.setServer(it, server.token)
                    }
                    CommitField(
                        "朗读服务器 Token",
                        server.token,
                        "由配对自动获取，留空表示无鉴权",
                        secret = true,
                    ) {
                        viewModel.setServer(server.baseUrl, it)
                    }
                }

                HorizontalDivider()
                VoiceManagement(
                    voices = voices,
                    enabled = server.isConfigured,
                    onFetch = viewModel::fetchVoices,
                    onDelete = { confirmDeleteVoice = it },
                    onAdd = { addingVoice = true },
                )

                HorizontalDivider()
                SectionTitle("翻译")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    TranslationMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            // Material slides a tick in beside the label when a segment is
                            // selected, which shunts the label along with it. The segment
                            // already changes colour; the tick only makes the row twitch.
                            icon = {},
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
                    CommitField("火山引擎 App ID", translation.appId, "翻译服务的控制台 App ID") {
                        viewModel.setTranslationCredentials(it, translation.accessKey)
                    }
                    CommitField("火山引擎 Access Key", translation.accessKey, "翻译服务的密钥", secret = true) {
                        viewModel.setTranslationCredentials(translation.appId, it)
                    }
                }

                HorizontalDivider()
                SectionTitle("外观")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ReadingTheme.entries.forEachIndexed { index, theme ->
                        SegmentedButton(
                            icon = {},
                            selected = reading.readingTheme == theme,
                            onClick = { viewModel.setTheme(theme) },
                            shape = SegmentedButtonDefaults.itemShape(index, ReadingTheme.entries.size)
                        ) { Text(theme.label) }
                    }
                }

                // 语速、字号、每段字数在阅读器里调整——那是它们生效的地方，
                // 也避免同一个设置有两个入口。主题留在这里，因为书库页也要用它。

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

            FeedbackOverlay(voices.error?.let { Feedback(it, FeedbackTone.Alarm) }, onDismiss = { viewModel.dismissVoiceError() })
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
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SectionTitle("音色管理")
        IconButton(onClick = onFetch, enabled = enabled && !voices.loading) {
            if (voices.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(Icons.Default.Refresh, contentDescription = "刷新音色列表")
        }
    }
    Text(
        "上传的音色可以在每本书里单独选用。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (voices.voices.isEmpty()) {
        Text(
            if (enabled) "还没有音色" else "请先填写服务器地址",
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

    OutlinedButton(onClick = onAdd, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("＋ 添加音色")
    }
}

// ── Shared ────────────────────────────────────────────────────────────────────

/**
 * Whether the reading server is there, and the one thing to do about it.
 *
 * A dot and a line of text rather than a filled field: connected is the state most of
 * the time, and a screen that shouts about a working connection has spent its emphasis
 * on nothing. The button only says what pressing it does.
 */
@Composable
private fun ServerStatus(connected: Boolean, address: String, onConnect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .background(
                    if (connected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline,
                    CircleShape,
                )
        )
        Column(Modifier.weight(1f)) {
            Text(
                if (connected) "已连接" else "未连接",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                // The address is worth showing but not worth typing: it says which
                // machine, for someone who runs more than one.
                if (connected) address.removePrefix("http://")
                else "未连接时所有书都用内置音色朗读",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onConnect) { Text(if (connected) "重新连接" else "查找服务器") }
    }
}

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
