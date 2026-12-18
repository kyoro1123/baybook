package com.example.readio.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.data.model.ModelPack
import com.example.readio.data.model.PackState
import com.example.readio.domain.model.megabytes
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.ButtonKind
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.LargeTitle
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.PillButton
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.theme.Palette
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val cacheBytes by viewModel.cacheBytes.collectAsStateWithLifecycle()
    SettingsContent(
        packs = packs,
        packBytes = ModelPack.entries.associateWith(viewModel::bytes),
        supported = viewModel.supported,
        cacheBytes = cacheBytes,
        accelerator = viewModel.accelerator(),
        version = viewModel.version,
        onBack = onBack,
        onDownload = viewModel::download,
        onClearCache = viewModel::clearCache,
    )
}

/** The settings page as a function of its state, so it can be rendered without a device. */
@Composable
fun SettingsContent(
    packs: Map<ModelPack, PackState>,
    packBytes: Map<ModelPack, Long>,
    supported: Boolean,
    cacheBytes: Long?,
    accelerator: String,
    version: String,
    onBack: () -> Unit,
    onDownload: (ModelPack) -> Unit,
    onClearCache: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }

    if (confirmClear) {
        GlassAlert(
            title = "清除朗读缓存？",
            message = "听过的句子会被删除，再听时重新生成。阅读进度不受影响。",
            onDismiss = { confirmClear = false },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { confirmClear = false },
                AlertAction("清除", AlertRole.Destructive) { confirmClear = false; onClearCache() },
            ),
        )
    }

    GlassScaffold(
        topBar = { GlassTopBar(navigation = { BackButton(onBack) }) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 48.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { LargeTitle("设置") }

            item {
                Section(
                    header = "模型",
                    footer = if (supported) "只在连着 Wi-Fi 时下载。下载完成后，朗读和翻译都在手机上完成，不需要联网。"
                    else "这台手机的处理器太旧，无法在本机朗读和翻译。",
                ) {
                    ModelPack.entries.forEachIndexed { index, pack ->
                        if (index > 0) RowDivider()
                        ModelRow(
                            pack = pack,
                            state = packs[pack] ?: PackState.Missing,
                            bytes = packBytes[pack] ?: 0,
                            enabled = supported,
                            onDownload = { onDownload(pack) },
                        )
                    }
                }
            }

            item {
                Section(header = "存储", footer = "听过的句子会留在手机上，重听和试听不用再等。超过 2 GB 时自动删除最久没听的。") {
                    ListRow(
                        title = "朗读缓存",
                        value = cacheBytes?.let { "${it.megabytes} MB" } ?: "…",
                        trailing = {
                            PillButton(
                                "清除", { confirmClear = true },
                                kind = ButtonKind.Tinted,
                                enabled = (cacheBytes ?: 0) > 0,
                            )
                        },
                    )
                }
            }

            item {
                Section(header = "关于") {
                    ListRow(title = "朗读加速", value = accelerator)
                    RowDivider()
                    ListRow(title = "版本", value = version)
                }
            }
        }
    }
}

/**
 * A model as a row: what it is for, how big, and the one thing to do about it. The
 * state is said in words and shown by shape — a button, a spinner, a tick — not by
 * colour alone.
 */
@Composable
private fun ModelRow(
    pack: ModelPack,
    state: PackState,
    bytes: Long,
    enabled: Boolean,
    onDownload: () -> Unit,
) {
    val purpose = when (pack) {
        ModelPack.SPEECH -> "听书必需"
        ModelPack.TRANSLATION -> "点「译」看译文时使用"
    }
    val size = "${bytes.megabytes} MB"
    val subtitle = when (state) {
        PackState.Missing -> "$purpose · $size"
        is PackState.Downloading -> "下载中 ${(state.fraction * 100).roundToInt()}% · $size"
        PackState.Verifying -> "正在校验…"
        PackState.Ready -> "已就绪 · $size"
        PackState.Failed -> "下载没有完成，可以再试一次"
    }
    ListRow(
        title = pack.label,
        subtitle = subtitle,
        trailing = {
            when (state) {
                PackState.Missing, PackState.Failed -> PillButton(
                    if (state == PackState.Failed) "重试" else "下载",
                    onDownload,
                    kind = ButtonKind.Tinted,
                    enabled = enabled,
                )
                is PackState.Downloading, PackState.Verifying ->
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Accent)
                PackState.Ready ->
                    Icon(Icons.Rounded.CheckCircle, "已就绪", tint = Palette.Positive, modifier = Modifier.size(22.dp))
            }
        },
    )
}
