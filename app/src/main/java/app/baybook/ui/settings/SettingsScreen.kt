package app.baybook.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baybook.R
import app.baybook.data.device.NpuState
import app.baybook.data.model.DownloadState
import app.baybook.data.model.ModelPack
import app.baybook.data.update.AppUpdate
import app.baybook.domain.model.Language
import app.baybook.domain.model.megabytes
import app.baybook.ui.design.CornerButtons
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.Lamp
import app.baybook.ui.design.LargeTitle
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.TextAction
import app.baybook.ui.design.Tick
import app.baybook.ui.design.crossFade
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.theme.Palette

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val cacheBytes by viewModel.cacheBytes.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val npu by viewModel.npuState.collectAsStateWithLifecycle()
    val update by viewModel.updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var choosing by remember { mutableStateOf<ModelPack?>(null) }
    choosing?.let { pack ->
        SourceSheet(
            measure = { viewModel.speed(pack, it) },
            onPick = { viewModel.download(pack, it) },
            onDismiss = { choosing = null },
        )
    }
    SettingsContent(
        // What the screen is showing now, which is the system's choice until one is made here.
        appLanguage = AppLanguage.current(LocalConfiguration.current).takeIf { AppLanguage.switchable },
        onAppLanguage = { AppLanguage.set(context, it) },
        appearance = appearance,
        onAppearance = {
            viewModel.setAppearance(it)
            it.apply(context)
        },
        packs = packs,
        packBytes = ModelPack.entries.associateWith(viewModel::bytes),
        supported = viewModel.supported,
        npu = npu,
        onNpu = viewModel::setNpu,
        cacheBytes = cacheBytes,
        version = viewModel.version,
        update = update,
        onBack = onBack,
        onDownload = { choosing = it },
        onClearCache = viewModel::clearCache,
        onUpdate = viewModel.updates::download,
        onOpenFolder = viewModel.updates::openFolder,
    )
}

/** The settings page as a function of its state, so it can be rendered without a device. */
@Composable
fun SettingsContent(
    /** Null where the phone cannot switch it (before Android 13): the system language applies. */
    appLanguage: Language?,
    onAppLanguage: (Language) -> Unit,
    /** Null for the moment before it is known. */
    appearance: Appearance?,
    onAppearance: (Appearance) -> Unit,
    packs: Map<ModelPack, DownloadState>,
    packBytes: Map<ModelPack, Long>,
    supported: Boolean,
    /** Null for the moment before the chip has been asked. */
    npu: NpuState?,
    onNpu: (Boolean) -> Unit,
    cacheBytes: Long?,
    version: String,
    /** The newest release, when it is not the one installed. */
    update: AppUpdate? = null,
    onBack: () -> Unit,
    onDownload: (ModelPack) -> Unit,
    onClearCache: () -> Unit,
    onUpdate: () -> Unit = {},
    onOpenFolder: () -> Unit = {},
) {
    var confirmClear by remember { mutableStateOf(false) }

    if (confirmClear) {
        GlassAlert(
            title = stringResource(R.string.clear_cache_title),
            message = stringResource(R.string.clear_cache_message),
            confirm = stringResource(R.string.clear),
            onConfirm = onClearCache,
            onDismiss = { confirmClear = false },
        )
    }

    GlassScaffold(
        topBar = { CornerButtons(onBack) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 48.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { LargeTitle(stringResource(R.string.settings), Modifier.padding(horizontal = PageInset)) }

            // First: a reader who cannot read the rest of the page has to find this.
            // Each option is written in its own language for the same reason.
            if (appLanguage != null) {
                item {
                    Section(header = stringResource(R.string.app_language)) {
                        SegmentedControl(
                            options = Language.entries.map { it.label },
                            selected = Language.entries.indexOf(appLanguage),
                            onSelect = { onAppLanguage(Language.entries[it]) },
                        )
                    }
                }
            }

            item {
                Section(header = stringResource(R.string.appearance)) {
                    if (appearance == null) Spacer(Modifier.height(44.dp))
                    else SegmentedControl(
                        options = Appearance.entries.map { stringResource(it.label) },
                        selected = appearance.ordinal,
                        onSelect = { onAppearance(Appearance.entries[it]) },
                    )
                }
            }

            item {
                Section(
                    header = stringResource(R.string.downloads),
                    footer = if (supported) null else stringResource(R.string.error_engine_unsupported),
                ) {
                    AppRow(update, onDownload = onUpdate, onOpenFolder = onOpenFolder)
                    ModelPack.entries.forEach { pack ->
                        RowDivider()
                        ModelRow(
                            pack = pack,
                            state = packs[pack] ?: DownloadState.Missing,
                            bytes = packBytes[pack] ?: 0,
                            enabled = supported,
                            onDownload = { onDownload(pack) },
                        )
                    }
                }
            }

            // Right above the cache, which it sends the reader to.
            if (npu != null) {
                item {
                    val haptic = rememberHaptics()
                    Section(header = stringResource(R.string.performance)) {
                        ListRow(
                            title = stringResource(R.string.npu),
                            // No light where there is nothing to light: red would say it is broken.
                            mark = if (npu.supported) { { Lamp(working = npu.on && !npu.failed) } } else null,
                            subtitle = stringResource(
                                when {
                                    !npu.supported -> R.string.npu_unsupported
                                    npu.failed -> R.string.npu_failed
                                    else -> R.string.npu_hint
                                }
                            ),
                            trailing = {
                                AnimatedContent(
                                    targetState = npu.on,
                                    transitionSpec = { crossFade() },
                                    contentAlignment = Alignment.CenterEnd,
                                    label = "npu",
                                ) { on ->
                                    TextAction(
                                        stringResource(if (on) R.string.turn_off else R.string.turn_on),
                                        onClick = {
                                            haptic(if (on) Haptic.ToggleOff else Haptic.ToggleOn)
                                            onNpu(!on)
                                        },
                                        enabled = npu.supported,
                                    )
                                }
                            },
                        )
                    }
                }
            }

            item {
                Section(header = stringResource(R.string.storage)) {
                    ListRow(
                        title = stringResource(R.string.cache),
                        value = cacheBytes?.let { "${it.megabytes} MB" } ?: "…",
                        trailing = {
                            TextAction(
                                stringResource(R.string.clear), { confirmClear = true },
                                enabled = (cacheBytes ?: 0) > 0,
                            )
                        },
                    )
                }
            }

            // Always the version running, whatever the downloads above have to offer.
            item {
                Section(header = stringResource(R.string.about)) {
                    ListRow(title = stringResource(R.string.version), value = version)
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
    state: DownloadState,
    bytes: Long,
    enabled: Boolean,
    onDownload: () -> Unit,
) {
    val purpose = stringResource(
        when (pack) {
            ModelPack.SPEECH -> R.string.model_speech_purpose
            ModelPack.TRANSLATION -> R.string.model_translation_purpose
        }
    )
    val size = "${bytes.megabytes} MB"
    val ready = stringResource(R.string.model_ready)
    val subtitle = when (state) {
        DownloadState.Missing -> "$purpose · $size"
        is DownloadState.Downloading -> stringResource(R.string.model_downloading, state.percent, size)
        DownloadState.Verifying -> stringResource(R.string.model_verifying)
        DownloadState.Ready -> "$ready · $size"
        DownloadState.Failed -> stringResource(R.string.model_failed)
    }
    DownloadRow(stringResource(pack.label), subtitle, state, enabled, onDownload)
}

/**
 * The app itself, first among the downloads and told the same way: installed, or a
 * newer one to get. Fetched is not installed, so the tick waits for that. Until then the row
 * leads to the Download folder: one word looks like the link, the whole row answers.
 */
@Composable
private fun AppRow(update: AppUpdate?, onDownload: () -> Unit, onOpenFolder: () -> Unit) {
    val state = update?.download ?: DownloadState.Ready
    val fetched = update != null && state == DownloadState.Ready
    DownloadRow(
        title = stringResource(R.string.app_name),
        subtitle = when {
            update == null -> stringResource(R.string.update_installed)
            fetched -> folderLink(update.release.toString())
            state is DownloadState.Downloading -> stringResource(R.string.model_downloading, state.percent, update.release.toString())
            state == DownloadState.Failed -> stringResource(R.string.update_failed)
            else -> stringResource(R.string.update_missing, update.release.toString())
        },
        state = state,
        onDownload = onDownload,
        onClick = onOpenFolder.takeIf { fetched },
        ticked = !fetched,
    )
}

@Composable
private fun folderLink(release: String): AnnotatedString {
    val folder = stringResource(R.string.update_folder)
    val text = stringResource(R.string.update_ready, release, folder)
    // The last one: the sentence may say "downloaded" before it names the folder.
    val at = text.lastIndexOf(folder)
    return AnnotatedString(
        text,
        listOf(
            AnnotatedString.Range(
                SpanStyle(color = Palette.Accent, textDecoration = TextDecoration.Underline), at, at + folder.length,
            )
        ),
    )
}

@Composable
private fun DownloadRow(
    title: String,
    subtitle: CharSequence,
    state: DownloadState,
    enabled: Boolean = true,
    onDownload: () -> Unit,
    onClick: (() -> Unit)? = null,
    /** Whether having arrived is all there is to it. */
    ticked: Boolean = true,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailing = {
            // Button, ring, tick: each gives way to the next by fading, keyed on the kind of
            // state so the ring is not rebuilt on every percent.
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = { crossFade() },
                contentAlignment = Alignment.CenterEnd,
                label = "pack",
            ) { shown ->
                when (shown) {
                    DownloadState.Missing, DownloadState.Failed -> TextAction(
                        stringResource(if (shown == DownloadState.Failed) R.string.retry else R.string.download),
                        onDownload,
                        enabled = enabled,
                    )
                    // The ring fills with the download: the system reports how far it is,
                    // so a spinner that says only "busy" was throwing that away.
                    is DownloadState.Downloading -> {
                        val fraction by animateFloatAsState(shown.fraction, tween(MOTION_MS * 2), label = "download")
                        CircularProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Palette.Accent,
                            trackColor = Palette.SecondaryFill,
                        )
                    }
                    DownloadState.Verifying ->
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Accent)
                    DownloadState.Ready -> if (ticked) Tick(stringResource(R.string.model_ready), Palette.SecondaryLabel)
                }
            }
        },
    )
}
