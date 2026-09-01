package com.example.readio.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The one place anything transient is said.
 *
 * Every screen used to grow its own way of speaking — a dialog here, a snackbar there,
 * a strip of text somewhere else — and between them they said far too much. This is a
 * single quiet surface: a lozenge that fades up over whatever is underneath, holds for
 * a few seconds, and leaves without being dismissed.
 *
 * It does not take an action button and it does not take a title. Anything that needs
 * either is not feedback — it is a decision, and decisions belong in a dialog where the
 * reader has to answer. Keeping that line sharp is what stops this from filling up
 * again.
 *
 * Errors and confirmations look the same on purpose. A red banner for something the
 * reader can do nothing about is alarm without information; the words carry the weight,
 * and [tone] only distinguishes the rare case worth the extra colour.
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
) {
    // Keyed on the message so a second one arriving during the first restarts the clock
    // rather than inheriting what was left of it.
    LaunchedEffect(feedback?.message) {
        if (feedback != null) {
            delay(DWELL_MS)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut(),
        modifier = modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor =
                    if (feedback?.tone == FeedbackTone.Alarm) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = feedback?.message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 340.dp)
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                )
            }
        }
    }
}

/** Long enough to read a sentence, short enough not to become part of the furniture. */
private const val DWELL_MS = 2600L
