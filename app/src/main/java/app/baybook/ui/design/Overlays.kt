package app.baybook.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.baybook.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * A sheet that rises over the screen as a floating [panel]: inset from the sides and
 * bottom, rounded all round, one hairline edge — the same object as the reader's player,
 * only taller. It lives in its own window, where nothing behind it can be sampled for
 * blur, so it is solid instead — any see-through let the page's text ghost behind the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable SheetScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
        scrimColor = Color(0x8C000000),
        shape = RectangleShape,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
    ) {
        // Never the whole screen: a strip of the page always shows above the sheet, to tap
        // or to pull the sheet down by. Taller content scrolls inside it.
        val tallest = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * SHEET_MAX_FRACTION
        Column(
            Modifier
                .heightIn(max = tallest)
                // A tall sheet stops short of the status bar: the clock, signal and battery
                // stay visible, and the panel keeps the same margin at the top as below.
                .statusBarsPadding()
                .padding(top = SheetInset)
                .navigationBarsPadding()
                .padding(horizontal = SheetInset)
                .padding(bottom = SheetInset)
                .fillMaxWidth()
                .clip(PanelShape)
                .background(WindowPanelFill)
                .border(1.dp, Palette.GlassEdge, PanelShape),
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
                    modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 10.dp),
                )
            }
            Column(Modifier.padding(bottom = 8.dp)) { SheetScope(this, close).content() }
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

/**
 * The panel's material in a window of its own (a sheet, an alert), where nothing behind
 * can be blurred: the same fill glass falls back to, so it reads as the player's panel
 * rather than a lighter card of its own.
 */
private val WindowPanelFill = Palette.GlassFallback

/** Tighter than [PanelInset]: a sheet is large, and a wide margin would only waste the screen. */
private val SheetInset = 8.dp

// ── Alerts ────────────────────────────────────────────────────────────────────

enum class AlertRole { Default, Cancel, Destructive }

data class AlertAction(
    val label: String,
    val role: AlertRole = AlertRole.Default,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * A decision, in iOS's alert shape: centred, narrow, the question in bold and the
 * consequence beneath it, buttons divided by hairlines. Two actions sit side by side;
 * more stack. Cancel is always the plain one, the destructive one is always red.
 */
@Composable
fun GlassAlert(
    title: String,
    onDismiss: () -> Unit,
    actions: List<AlertAction>,
    message: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(min = 270.dp, max = 320.dp)
                .clip(PanelShape)
                .background(WindowPanelFill)
                .border(1.dp, Palette.GlassEdge, PanelShape),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 20.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Label.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                    )
                }
                content?.let { Column(Modifier.fillMaxWidth().padding(top = 8.dp), content = it) }
            }
            Hairline()
            if (actions.size == 2) {
                Row(Modifier.fillMaxWidth().height(48.dp)) {
                    // Each button fills the row: sized to its text, the label sat at the
                    // top of the row instead of centred against the divider.
                    AlertButton(actions[0], Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.width(0.5.dp).fillMaxHeight().background(Palette.Separator))
                    AlertButton(actions[1], Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                actions.forEachIndexed { index, action ->
                    if (index > 0) Hairline()
                    AlertButton(action, Modifier.fillMaxWidth().height(48.dp))
                }
            }
        }
    }
}

@Composable
private fun AlertButton(action: AlertAction, modifier: Modifier) {
    Box(
        modifier.pressable(enabled = action.enabled, onClick = action.onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            action.label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (action.role == AlertRole.Cancel) FontWeight.Normal else FontWeight.SemiBold,
            ),
            color = when {
                !action.enabled -> Palette.TertiaryLabel
                action.role == AlertRole.Destructive -> Palette.Destructive
                else -> Palette.Accent
            },
        )
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(Palette.Separator))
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
 * Errors and confirmations look the same on purpose; [tone] only tints the rare one
 * worth alarm, and the words carry the weight.
 */
enum class FeedbackTone { Neutral, Alarm }

data class Feedback(val message: String, val tone: FeedbackTone = FeedbackTone.Neutral)

/**
 * Place in a [GlassScaffold]'s overlay, passing the padding it hands over: the notice
 * then sits just above the bottom bar on a screen that has one, and just above the
 * system bar on one that does not — the same place, everywhere. The caller owns the
 * state and clears it through [onDismiss]; passing null simply lets it fade away.
 */
@Composable
fun BoxScope.FeedbackOverlay(
    feedback: Feedback?,
    onDismiss: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val bottomBar = padding.calculateBottomPadding()
    // Cleared the moment it is dismissed, but the fade-out still needs words to fade.
    val shown = rememberLastNonNull(feedback)
    val dismiss by rememberUpdatedState(onDismiss)
    val haptic = rememberHaptics()
    // Keyed on the message so a second one arriving during the first restarts the clock.
    LaunchedEffect(feedback?.message) {
        if (feedback != null) {
            // Felt as well as seen: something the reader asked for went wrong.
            if (feedback.tone == FeedbackTone.Alarm) haptic(Haptic.Reject)
            delay(DWELL_MS)
            dismiss()
        }
    }

    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn(tween(PANEL_MOTION_MS)) + slideInVertically(tween(PANEL_MOTION_MS)) { it / 3 },
        exit = fadeOut(tween(PANEL_MOTION_MS)) + slideOutVertically(tween(PANEL_MOTION_MS)) { it / 3 },
        modifier = modifier
            .align(Alignment.BottomCenter)
            .then(if (bottomBar > 0.dp) Modifier.padding(bottom = bottomBar) else Modifier.navigationBarsPadding())
            .padding(bottom = 12.dp, start = PanelInset, end = PanelInset),
    ) {
        Row(
            Modifier
                .widthIn(max = 360.dp)
                // Half a single line's height, so one line is a capsule and a wrapped
                // notice keeps soft corners instead of turning into a lozenge.
                .panel(LocalHazeState.current, RoundedCornerShape(24.dp))
                .heightIn(min = 48.dp)
                .padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (shown?.tone == FeedbackTone.Alarm) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Palette.Destructive))
            }
            Text(
                text = shown?.message.orEmpty(),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Center,
            )
        }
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
private const val SHEET_MAX_FRACTION = 0.85f

/** Long enough to read a sentence, short enough not to become part of the furniture. */
private const val DWELL_MS = 2800L
