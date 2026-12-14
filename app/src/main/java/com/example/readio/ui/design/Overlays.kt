package com.example.readio.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.readio.ui.theme.Palette
import kotlinx.coroutines.delay

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * A sheet that rises over the screen. It lives in its own window, where nothing behind
 * it can be sampled for blur, so it is the deepest glass tone instead — near-opaque,
 * edged, with a grabber — and the dimmed screen behind does the rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    skipPartiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded),
        containerColor = SheetFill,
        contentColor = Palette.Label,
        scrimColor = Color(0x8C000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 8.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Palette.TertiaryLabel)
            )
        },
    ) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 10.dp),
            )
        }
        Column(Modifier.navigationBarsPadding(), content = content)
    }
}

private val SheetFill = Color(0xF5161618)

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
                .clip(RoundedCornerShape(16.dp))
                .background(AlertFill),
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
                Row(Modifier.fillMaxWidth().height(46.dp)) {
                    AlertButton(actions[0], Modifier.weight(1f))
                    Box(Modifier.width(0.5.dp).height(46.dp).background(Palette.Separator))
                    AlertButton(actions[1], Modifier.weight(1f))
                }
            } else {
                actions.forEachIndexed { index, action ->
                    if (index > 0) Hairline()
                    AlertButton(action, Modifier.fillMaxWidth().height(46.dp))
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

private val AlertFill = Color(0xF22A2A2C)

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
 * Place inside a [Box] that fills the screen, as the last child. The caller owns the
 * state and clears it through [onDismiss]; passing null simply lets it fade away.
 */
@Composable
fun BoxScope.FeedbackOverlay(
    feedback: Feedback?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottomOffset: androidx.compose.ui.unit.Dp = 120.dp,
) {
    // Keyed on the message so a second one arriving during the first restarts the clock.
    LaunchedEffect(feedback?.message) {
        if (feedback != null) {
            delay(DWELL_MS)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn() + slideInVertically { it / 2 } + scaleIn(initialScale = 0.92f),
        exit = fadeOut(),
        modifier = modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = bottomOffset, start = 24.dp, end = 24.dp),
    ) {
        Row(
            Modifier
                .widthIn(max = 360.dp)
                .glass(LocalHazeState.current, CircleShape)
                .heightIn(min = 44.dp)
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (feedback?.tone == FeedbackTone.Alarm) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Palette.Destructive))
            }
            Text(
                text = feedback?.message.orEmpty(),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Long enough to read a sentence, short enough not to become part of the furniture. */
private const val DWELL_MS = 2800L
