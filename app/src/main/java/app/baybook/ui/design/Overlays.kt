package app.baybook.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.baybook.R
import app.baybook.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * A sheet that rises over the screen as a floating [panel]: inset from the sides and
 * bottom, rounded all round — the same object as the reader's player, only taller.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    /** False for contents that scroll by themselves, as a long list does. */
    scrolls: Boolean = true,
    /** Of its glass, see [panel]. */
    thickness: () -> Float = { 0f },
    content: @Composable SheetScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val backdrop = rememberSheetBackdrop()
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val close = remember(state, scope) {
        { scope.launch { state.hide() }.invokeOnCompletion { dismiss() }; Unit }
    }
    // Material's sheet is only the mechanism here — the scrim, the drag, the slide. Its
    // own surface is left invisible and the panel is drawn inside it: a modifier on the
    // sheet lands on its full-screen container, so an inset or outline put there would
    // frame the whole screen rather than the sheet.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.Transparent,
        contentColor = Palette.Label,
        scrimColor = Palette.Scrim,
        shape = RectangleShape,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
    ) {
        // Never the whole screen: a strip of the page always shows above the sheet, to tap
        // or to pull the sheet down by. Taller content scrolls inside it.
        Column(
            Modifier
                .heightIn(max = windowHeight(SHEET_MAX_SHARE))
                // A tall sheet stops short of the status bar: the clock, signal and battery
                // stay visible, and the panel keeps the same margin at the top as below.
                .statusBarsPadding()
                .padding(top = PanelInset)
                .navigationBarsPadding()
                .padding(horizontal = PanelInset)
                .padding(bottom = PanelInset)
                .fillMaxWidth()
                .backdropSource(backdrop)
                .panel(thickness = thickness),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Palette.TertiaryLabel)
            )
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = PageInset).padding(top = 4.dp),
                )
            }
            Column((if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(bottom = 8.dp)) {
                CompositionLocalProvider(LocalBackdrop provides backdrop) { SheetScope(this, close).content() }
            }
        }
    }
}

/**
 * A [GlassSheet]'s content: a column that can also put the sheet away. A choice made in
 * the sheet closes it with [close], which slides it down the way it rose (Material's
 * 300 ms both ways); calling the dismiss callback directly would take the sheet away in
 * one frame.
 */
class SheetScope internal constructor(column: ColumnScope, private val hide: () -> Unit) : ColumnScope by column {
    fun close() = hide()
}

/** The head of what a sheet's panel turns into when one of its rows is opened: the way back, and what this is. */
@Composable
fun SheetHeader(
    title: String,
    onBack: () -> Unit,
    below: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PageInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The arrow, as it is seen, on the line everything else begins on.
        Box(Modifier.outset(start = 17.dp)) { BackButton(onBack) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            below()
        }
        actions()
    }
}

// ── Alerts ────────────────────────────────────────────────────────────────────

/**
 * A decision, in iOS's alert shape, in the middle of the screen with everything behind it dimmed:
 * where every phone asks before something is gone for good. Over a sheet its glass shows the sheet.
 */
@Composable
fun GlassAlert(
    title: String,
    message: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Gone from the caller's state only once it has faded: the window closes with it.
    var leaving by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { leaving = true }, DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        // The panel comes and goes by itself, the same on every phone. The dimming is the
        // window's: Android fades it in, but would take it away in one frame.
        SideEffect { window.setWindowAnimations(0) }
        val shown = remember { Animatable(0f) }
        LaunchedEffect(leaving) {
            if (leaving) {
                val dim = window.attributes.dimAmount
                shown.animateTo(0f, tween(PANEL_EXIT_MS)) { window.setDimAmount(dim * value) }
                onDismiss()
            } else shown.animateTo(1f, tween(ALERT_MS, easing = LinearOutSlowInEasing))
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Beside the panel, not round it, or a touch on its words would count as one outside.
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { leaving = true } })
            Box(
                Modifier
                    // Settles down onto the page from a little nearer; leaving, it only fades.
                    .graphicsLayer {
                        alpha = shown.value
                        val size = if (leaving) 1f else 1.2f - 0.2f * shown.value
                        scaleX = size
                        scaleY = size
                    }
                    .padding(ShadeReach),
            ) {
                AlertPanel(title, message, { if (!leaving) onConfirm() }) { leaving = true }
            }
        }
    }
}

/** As long as iOS takes over its own: long enough to be seen to arrive, where a decision is asked for. */
private const val ALERT_MS = 400

/**
 * What [GlassAlert] shows, apart from its window: what is about to be done in bold and the
 * consequence beneath it, both from the left, then two capsules side by side: leave it, or go
 * ahead. Going ahead always destroys something here, so it stands on red, and nothing else does.
 */
@Composable
fun AlertPanel(title: String, message: String?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.widthIn(min = 270.dp, max = 320.dp).panel { 1f }.padding(top = PageInset, bottom = AlertInset)) {
        Column(Modifier.padding(horizontal = PageInset), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium, color = Palette.Label.copy(alpha = 0.85f))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = AlertInset).padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AlertButton(stringResource(R.string.cancel), Palette.Label, Palette.TertiaryFill, onDismiss)
            AlertButton(stringResource(R.string.confirm), Color.White, Palette.DestructiveFill) { onConfirm(); onDismiss() }
        }
    }
}

/** Round the buttons, less than round the words: a capsule's curve then runs along the panel's. */
private val AlertInset = 12.dp

@Composable
private fun RowScope.AlertButton(label: String, color: Color, fill: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .height(48.dp)
            .background(fill, CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

// ── Feedback ──────────────────────────────────────────────────────────────────

/**
 * The one place anything transient is said.
 *
 * A glass capsule that rises over whatever is underneath, holds for a few seconds and
 * leaves without being dismissed. It takes no button and no title: anything that needs
 * either is a decision, and decisions belong in a [GlassAlert]. Keeping that line sharp
 * is what stops this from filling up again.
 *
 * What it says is always that something asked for went wrong: what went right shows by itself.
 *
 * Place in a [GlassScaffold]'s overlay, passing the padding it hands over: the notice
 * then sits just above the bottom bar on a screen that has one, and just above the
 * system bar on one that does not — the same place, everywhere. The caller owns the
 * state and clears it through [onDismiss]; passing null simply lets it fade away.
 */
@Composable
fun BoxScope.FeedbackOverlay(
    message: String?,
    onDismiss: () -> Unit,
    padding: PaddingValues,
) {
    val bottomBar = padding.calculateBottomPadding()
    // Cleared the moment it is dismissed, but the fade-out still needs words to fade.
    val shown = rememberLastNonNull(message)
    val dismiss by rememberUpdatedState(onDismiss)
    val haptic = rememberHaptics()
    // Keyed on the message so a second one arriving during the first restarts the clock.
    LaunchedEffect(message) {
        if (message != null) {
            // Felt as well as seen: something the reader asked for went wrong.
            haptic(Haptic.Reject)
            delay(DWELL_MS)
            dismiss()
        }
    }

    FloatingPanel(
        visible = message != null,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .then(if (bottomBar > 0.dp) Modifier.padding(bottom = bottomBar) else Modifier.navigationBarsPadding())
            .padding(bottom = 12.dp, start = PanelInset, end = PanelInset),
    ) {
        shown?.let { Notice(it) }
    }
}

/** What [FeedbackOverlay] shows, apart from its coming and going. */
@Composable
fun Notice(message: String) {
    Row(
        Modifier
            .widthIn(max = 360.dp)
            // Half a single line's height, so one line is a capsule and a wrapped
            // notice keeps soft corners instead of turning into a lozenge.
            .panel(RoundedCornerShape(24.dp))
            .heightIn(min = 48.dp)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Palette.Destructive))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The last non-null [value]: what a panel keeps drawing while it fades out after its
 * content has already been cleared. A plain holder rather than snapshot state, because
 * writing state during composition asks for a second composition pass every time.
 */
@Composable
fun <T : Any> rememberLastNonNull(value: T?): T? {
    val last = remember { LastValue<T>() }
    if (value != null) last.value = value
    return last.value
}

private class LastValue<T : Any> {
    var value: T? = null
}

/** How much of the screen a sheet may take at most. */
private const val SHEET_MAX_SHARE = 0.85f

/** Long enough to read a sentence, short enough not to become part of the furniture. */
private const val DWELL_MS = 2800L
