package app.baybook.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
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
import app.baybook.data.model.PackState
import app.baybook.domain.model.Language
import app.baybook.domain.model.megabytes
import app.baybook.ui.design.AlertAction
import app.baybook.ui.design.AlertRole
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.ButtonKind
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassIconButton
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.LargeTitle
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.theme.Palette

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val cacheBytes by viewModel.cacheBytes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // For the progress of a download that goes on after the app is left. Asked when one is
    // started, which is when it makes sense, and not waited for: a no costs only the notice.
    val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    SettingsContent(
        // What the screen is showing now, which is the system's choice until one is made here.
        appLanguage = AppLanguage.current(LocalConfiguration.current).takeIf { AppLanguage.switchable },
        onAppLanguage = { AppLanguage.set(context, it) },
        packs = packs,
        packBytes = ModelPack.entries.associateWith(viewModel::bytes),
        supported = viewModel.supported,
        cacheBytes = cacheBytes,
        version = viewModel.version,
        onBack = onBack,
        onDownload = {
            viewModel.download(it)
            if (Build.VERSION.SDK_INT >= 33) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        onPause = viewModel::pause,
        onClearCache = viewModel::clearCache,
    )
}

/** The settings page as a function of its state, so it can be rendered without a device. */
@Composable
fun SettingsContent(
    /** Null where the phone cannot switch it (before Android 13): the system language applies. */
    appLanguage: Language?,
    onAppLanguage: (Language) -> Unit,
    packs: Map<ModelPack, PackState>,
    packBytes: Map<ModelPack, Long>,
    supported: Boolean,
    cacheBytes: Long?,
    version: String,
    onBack: () -> Unit,
    onDownload: (ModelPack) -> Unit,
    onPause: (ModelPack) -> Unit,
    onClearCache: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }

    if (confirmClear) {
        GlassAlert(
            title = stringResource(R.string.clear_cache_title),
            message = stringResource(R.string.clear_cache_message),
            onDismiss = { confirmClear = false },
            actions = listOf(
                AlertAction(stringResource(R.string.cancel), AlertRole.Cancel) { confirmClear = false },
                AlertAction(stringResource(R.string.clear), AlertRole.Destructive) { confirmClear = false; onClearCache() },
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
            item { LargeTitle(stringResource(R.string.settings)) }

            // First: a reader who cannot read the rest of the page has to find this.
            // Each option is written in its own language for the same reason.
            if (appLanguage != null) {
                item {
                    Section(
                        header = stringResource(R.string.app_language),
                        footer = stringResource(R.string.app_language_footer),
                        bare = true,
                    ) {
                        SegmentedControl(
                            options = Language.entries.map { it.label },
                            selected = Language.entries.indexOf(appLanguage),
                            onSelect = { onAppLanguage(Language.entries[it]) },
                        )
                    }
                }
            }

            item {
                Section(
                    header = stringResource(R.string.models),
                    footer = stringResource(if (supported) R.string.models_footer else R.string.models_unsupported),
                ) {
                    ModelPack.entries.forEachIndexed { index, pack ->
                        if (index > 0) RowDivider()
                        ModelRow(
                            pack = pack,
                            state = packs[pack] ?: PackState.Missing,
                            bytes = packBytes[pack] ?: 0,
                            enabled = supported,
                            onDownload = { onDownload(pack) },
                            onPause = { onPause(pack) },
                        )
                    }
                }
            }

            item {
                Section(header = stringResource(R.string.storage), footer = stringResource(R.string.storage_footer)) {
                    ListRow(
                        title = stringResource(R.string.speech_cache),
                        value = cacheBytes?.let { "${it.megabytes} MB" } ?: "…",
                        trailing = {
                            PillButton(
                                stringResource(R.string.clear), { confirmClear = true },
                                kind = ButtonKind.Tinted,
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
    state: PackState,
    bytes: Long,
    enabled: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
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
        PackState.Missing -> "$purpose · $size"
        is PackState.Downloading -> stringResource(R.string.model_downloading, state.done.megabytes, bytes.megabytes)
        is PackState.Waiting -> stringResource(R.string.model_waiting, state.done.megabytes, bytes.megabytes)
        is PackState.Paused -> stringResource(R.string.model_paused, state.done.megabytes, bytes.megabytes)
        PackState.Verifying -> stringResource(R.string.model_verifying)
        PackState.Ready -> "$ready · $size"
        PackState.Failed -> stringResource(R.string.model_failed)
        is PackState.NoSpace -> stringResource(R.string.model_no_space, state.needed.megabytes)
    }
    ListRow(
        title = stringResource(pack.label),
        subtitle = subtitle,
        trailing = {
            // Button, ring, tick: each gives way to the next by fading, keyed on the kind of
            // state so the ring is not rebuilt on every report.
            AnimatedContent(
                targetState = state,
                contentKey = { if (it is PackState.Waiting) PackState.Downloading::class else it::class },
                transitionSpec = { fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS)) },
                contentAlignment = Alignment.CenterEnd,
                label = "pack",
            ) { shown ->
                when (shown) {
                    PackState.Missing, is PackState.Paused, PackState.Failed, is PackState.NoSpace -> PillButton(
                        stringResource(
                            when (shown) {
                                PackState.Missing -> R.string.download
                                is PackState.Paused -> R.string.resume
                                else -> R.string.retry
                            }
                        ),
                        onDownload,
                        kind = ButtonKind.Tinted,
                        enabled = enabled,
                    )
                    is PackState.Downloading -> PauseRing(shown.done.toFloat() / bytes, onPause)
                    is PackState.Waiting -> PauseRing(shown.done.toFloat() / bytes, onPause)
                    PackState.Verifying ->
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Accent)
                    PackState.Ready ->
                        Icon(Icons.Rounded.Check, ready, tint = Palette.SecondaryLabel, modifier = Modifier.size(20.dp))
                }
            }
        },
    )
}

/** How far a download has come, and the button that pauses it, in one: the ring fills around the glyph. */
@Composable
private fun PauseRing(progress: Float, onPause: () -> Unit) {
    val fraction by animateFloatAsState(progress, tween(MOTION_MS * 2), label = "download")
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { fraction },
            modifier = Modifier.size(32.dp),
            strokeWidth = 2.dp,
            color = Palette.Accent,
            trackColor = Palette.SecondaryFill,
        )
        GlassIconButton(
            Icons.Rounded.Pause, stringResource(R.string.pause), onPause,
            tint = Palette.Accent, iconSize = 16.dp,
        )
    }
}
