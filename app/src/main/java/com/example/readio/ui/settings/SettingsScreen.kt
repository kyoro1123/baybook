package com.example.readio.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.model.TranslationProvider
import com.example.readio.domain.model.megabytes
import com.example.readio.domain.usecase.VoiceUsage
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.Feedback
import com.example.readio.ui.design.FeedbackOverlay
import com.example.readio.ui.design.FieldRow
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassIconButton
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.LargeTitle
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.theme.Palette

/**
 * Global settings: the server, voices installed on it, how translation runs, and
 * storage. Anything about one book (its language and voice) lives on that book; type
 * size, chunk size and speed live in the reader, where their effect can be seen.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val server by viewModel.server.collectAsStateWithLifecycle()
    val translation by viewModel.translation.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    val clearing by viewModel.clearing.collectAsStateWithLifecycle()
    val discovery by viewModel.discovery.collectAsStateWithLifecycle()
    val probe by viewModel.probe.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()

    // Asked on arrival and whenever the address or token changes: the state shown has
    // to be the server's real answer, not a memory of having been configured once.
    LaunchedEffect(server.baseUrl, server.token) { viewModel.refreshServer() }

    var confirmClear by remember { mutableStateOf(false) }
    var addingVoice by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var confirmDeleteVoice by remember { mutableStateOf<String?>(null) }
    var manual by rememberSaveable { mutableStateOf(false) }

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
        VoiceUploadSheet(
            uploading = voices.uploading,
            onUpload = { name, language, transcript, audio ->
                viewModel.uploadVoice(name, language, transcript, audio) { addingVoice = false }
            },
            onDismiss = { addingVoice = false },
        )
    }

    if (confirmClear) {
        GlassAlert(
            title = "清除所有音频缓存？",
            message = "所有已缓存的章节音频将被删除，需要重新合成。阅读进度不受影响。",
            onDismiss = { confirmClear = false },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { confirmClear = false },
                AlertAction("清除", AlertRole.Destructive) { confirmClear = false; viewModel.clearAllAudio() },
            ),
        )
    }

    confirmDeleteVoice?.let { voiceId ->
        val name = voices.voices.firstOrNull { it.id == voiceId }?.displayName ?: voiceId
        // The cascade reaches the server and cannot be undone, so the alert names what
        // is actually at stake rather than describing the shape of the damage.
        val usage by produceState<VoiceUsage?>(null, voiceId) { value = viewModel.voiceUsage(voiceId) }
        GlassAlert(
            title = "删除音色「$name」？",
            message = buildString {
                append("音色将从服务器删除，用到它的书回落到系统朗读。")
                usage?.let {
                    if (it.bookTitles.isNotEmpty()) append("\n正在使用：${it.bookTitles.joinToString("、")}")
                    if (it.audioBytes > 0) append("\n将清除 ${it.audioBytes.megabytes} MB 已缓存音频。")
                }
            },
            onDismiss = { confirmDeleteVoice = null },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { confirmDeleteVoice = null },
                AlertAction("删除", AlertRole.Destructive) { confirmDeleteVoice = null; viewModel.deleteVoice(voiceId) },
            ),
        )
    }

    GlassScaffold(
        topBar = { GlassTopBar(navigation = { BackButton(onBack) }) },
        overlay = { padding ->
            FeedbackOverlay(notice?.let { Feedback(it) }, onDismiss = viewModel::dismissNotice, padding = padding)
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 48.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { LargeTitle("设置") }

            // ── Server ───────────────────────────────────────────────────────
            item {
                Section(
                    header = "朗读服务器",
                    footer = "克隆音色由局域网里的朗读服务器合成。未连接时，所有书都用系统朗读。",
                ) {
                    ListRow(
                        title = voices.health.title(),
                        subtitle = if (server.isConfigured) server.baseUrl.removePrefix("http://") else null,
                        leading = { HealthDot(voices.health) },
                        trailing = {
                            if (voices.health == ServerHealth.Checking) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.SecondaryLabel)
                            }
                        },
                        onClick = viewModel::refreshServer,
                    )
                    RowDivider()
                    ListRow(
                        title = if (server.isConfigured) "重新配对" else "查找服务器并配对",
                        titleColor = Palette.Accent,
                        onClick = { connecting = true },
                    )
                    RowDivider()
                    ListRow(
                        title = "手动设置",
                        value = if (manual) "收起" else null,
                        chevron = !manual,
                        onClick = { manual = !manual },
                    )
                    // The way out when scanning cannot work — a router with client
                    // isolation, a server behind a tunnel. Folded, because needing it is
                    // the exception and an escape hatch on display looks like a step.
                    AnimatedVisibility(manual) {
                        androidx.compose.foundation.layout.Column {
                            RowDivider()
                            FieldRow("地址", server.baseUrl, "http://192.168.1.2:8090", onCommit = {
                                viewModel.setServer(it, server.token)
                            })
                            RowDivider()
                            FieldRow(
                                "Token", server.token, "配对时自动获取",
                                onCommit = { viewModel.setServer(server.baseUrl, it) },
                                secret = true,
                                keyboardType = KeyboardType.Password,
                            )
                        }
                    }
                }
            }

            // ── Voices ───────────────────────────────────────────────────────
            item {
                Section(header = "音色", footer = "上传的音色可以在每本书的详情里单独选用。") {
                    voices.voices.forEach { voice ->
                        ListRow(
                            title = voice.displayName,
                            trailing = {
                                GlassIconButton(
                                    Icons.Rounded.DeleteOutline, "删除音色 ${voice.displayName}",
                                    onClick = { confirmDeleteVoice = voice.id },
                                    size = 40.dp, iconSize = 22.dp, tint = Palette.SecondaryLabel,
                                )
                            },
                        )
                        RowDivider()
                    }
                    ListRow(
                        title = "添加音色…",
                        titleColor = Palette.Accent,
                        enabled = voices.health is ServerHealth.Online,
                        onClick = { addingVoice = true },
                    )
                }
            }

            // ── Translation ──────────────────────────────────────────────────
            item {
                Section(
                    header = "长按翻译",
                    footer = if (translation.mode == TranslationMode.ONLINE)
                        "段落会发送到所选服务商。失败时自动改用设备内翻译。"
                    else "完全在设备上完成，不联网、不外传。首次使用需下载约 15 MB 语言包。",
                ) {
                    SegmentedControl(
                        options = TranslationMode.entries.map { it.label },
                        selected = TranslationMode.entries.indexOf(translation.mode),
                        onSelect = { viewModel.setTranslationMode(TranslationMode.entries[it]) },
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (translation.mode == TranslationMode.ONLINE) {
                item {
                    Section(header = "服务商") {
                        TranslationProvider.entries.forEachIndexed { index, provider ->
                            if (index > 0) RowDivider()
                            ListRow(
                                title = provider.label,
                                subtitle = provider.console.ifEmpty { "任何兼容 OpenAI 接口的服务" },
                                trailing = {
                                    if (translation.provider == provider) {
                                        Icon(Icons.Rounded.Check, "已选", tint = Palette.Accent, modifier = Modifier.size(20.dp))
                                    }
                                },
                                onClick = { viewModel.setTranslationProvider(provider) },
                            )
                        }
                    }
                }
                item {
                    Section(
                        header = "接口",
                        footer = "模型留空则用默认的 ${translation.provider.defaultModel.ifEmpty { "—" }}。",
                    ) {
                        FieldRow(
                            "API Key", translation.apiKey, "sk-…",
                            onCommit = viewModel::setTranslationKey,
                            secret = true,
                            keyboardType = KeyboardType.Password,
                        )
                        RowDivider()
                        FieldRow(
                            "模型", translation.model, translation.provider.defaultModel.ifEmpty { "模型名" },
                            onCommit = viewModel::setTranslationModel,
                            keyboardType = KeyboardType.Ascii,
                        )
                        if (translation.provider == TranslationProvider.CUSTOM) {
                            RowDivider()
                            FieldRow(
                                "地址", translation.customBaseUrl, "https://…/v1",
                                onCommit = viewModel::setTranslationBaseUrl,
                            )
                        }
                        RowDivider()
                        ListRow(
                            title = "测试",
                            titleColor = Palette.Accent,
                            subtitle = when (val p = probe) {
                                TranslationProbe.Idle -> null
                                TranslationProbe.Running -> "正在请求…"
                                is TranslationProbe.Passed -> "可用 · ${p.sample}"
                                is TranslationProbe.Failed -> p.reason
                            },
                            trailing = {
                                if (probe == TranslationProbe.Running) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.SecondaryLabel)
                                }
                            },
                            onClick = viewModel::testTranslation,
                        )
                    }
                }
            }

            // ── Storage ──────────────────────────────────────────────────────
            item {
                Section(header = "存储", footer = "按书清理在每本书的详情里。") {
                    ListRow(
                        title = "清除所有音频缓存",
                        titleColor = Palette.Destructive,
                        enabled = !clearing,
                        onClick = { confirmClear = true },
                    )
                }
            }

            // ── About ────────────────────────────────────────────────────────
            item {
                Section(header = "关于") {
                    ListRow(title = "版本", value = viewModel.version)
                }
            }
        }
    }
}

@Composable
private fun HealthDot(health: ServerHealth) {
    val color = when (health) {
        is ServerHealth.Online -> Palette.Positive
        ServerHealth.Checking -> Palette.Caution
        ServerHealth.Unauthorized, ServerHealth.Offline -> Palette.Destructive
        ServerHealth.Unconfigured -> Palette.TertiaryLabel
    }
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

private fun ServerHealth.title(): String = when (this) {
    is ServerHealth.Online -> if (voices > 0) "已连接 · $voices 个音色" else "已连接"
    ServerHealth.Checking -> "正在连接…"
    ServerHealth.Unauthorized -> "Token 无效，请重新配对"
    ServerHealth.Offline -> "连不上服务器"
    ServerHealth.Unconfigured -> "未连接"
}
