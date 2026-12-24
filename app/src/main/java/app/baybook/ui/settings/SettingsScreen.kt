package app.baybook.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baybook.R
import app.baybook.data.model.ModelPack
import app.baybook.data.model.DownloadState
import app.baybook.data.update.AppUpdate
import app.baybook.domain.model.Language
import app.baybook.domain.model.megabytes
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.LargeTitle
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.TextAction
import app.baybook.ui.theme.Palette
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val cacheBytes by viewModel.cacheBytes.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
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
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    packs: Map<ModelPack, DownloadState>,
    packBytes: Map<ModelPack, Long>,
    supported: Boolean,
    cacheBytes: Long?,
    version: String,
    /** The release that is out and not installed, if there is one. */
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
        topBar = { GlassTopBar(navigation = { BackButton(onBack) }) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 48.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { LargeTitle(stringResource(R.string.settings)) }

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
                    SegmentedControl(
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
                    if (update != null) {
                        UpdateRow(update, onDownload = onUpdate, onOpenFolder = onOpenFolder)
                        RowDivider()
                    }
                    ModelPack.entries.forEachIndexed { index, pack ->
                        if (index > 0) RowDivider()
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

            item {
                Section(header = stringResource(R.string.storage)) {
                    ListRow(
                        title = stringResource(R.string.speech_cache),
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
        is DownloadState.Downloading -> stringResource(R.string.model_downloading, (state.fraction * 100).roundToInt(), size)
        DownloadState.Verifying -> stringResource(R.string.model_verifying)
        DownloadState.Ready -> "$ready · $size"
        DownloadState.Failed -> stringResource(R.string.model_failed)
    }
    DownloadRow(stringResource(pack.label), subtitle, state, enabled, onDownload)
}

/**
 * The new version, first among the downloads. It ends at the package in the Download
 * folder: the reader installs it from there, when they like.
 */
@Composable
private fun UpdateRow(update: AppUpdate, onDownload: () -> Unit, onOpenFolder: () -> Unit) {
    DownloadRow(
        title = stringResource(R.string.update_title, update.release.toString()),
        subtitle = when (val state = update.download) {
            is DownloadState.Downloading -> stringResource(R.string.update_downloading, (state.fraction * 100).roundToInt())
            DownloadState.Ready -> stringResource(R.string.update_ready)
            DownloadState.Failed -> stringResource(R.string.update_failed)
            else -> stringResource(R.string.update_missing)
        },
        state = update.download,
        onDownload = onDownload,
        ready = { TextAction(stringResource(R.string.open_folder), onOpenFolder) },
    )
}

@Composable
private fun DownloadRow(
    title: String,
    subtitle: String,
    state: DownloadState,
    enabled: Boolean = true,
    onDownload: () -> Unit,
    /** What stands at the end of the row once it has arrived. */
    ready: @Composable () -> Unit = {
        Icon(
            Icons.Rounded.Check, stringResource(R.string.model_ready),
            tint = Palette.SecondaryLabel, modifier = Modifier.size(20.dp),
        )
    },
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        trailing = {
            // Button, ring, tick: each gives way to the next by fading, keyed on the kind of
            // state so the ring is not rebuilt on every percent.
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = { fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS)) },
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
                    DownloadState.Ready -> ready()
                }
            }
        },
    )
}
