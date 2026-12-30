package app.baybook.ui.design

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * The app's touch feedback: a few kinds, each with exactly one meaning, all the system's
 * own effects. Android's and Apple's guidance agree on the rules this follows: feedback
 * only for the reader's own actions, light for frequent ones, one effect per meaning,
 * and never something the app invents. The system's touch-feedback switch turns all of
 * it off, so there is no setting of our own. There are no sounds: the app's sound is the
 * voice, and anything else would land on top of it.
 *
 * What only leads somewhere (back, a sheet, a chapter, a dialog) stays still: the
 * screen changing is their answer, and a buzz on everything would mean nothing.
 *
 * Nothing the app does by itself vibrates — the voice moving to the next paragraph, the
 * chapter turning, the sleep timer running out (the reader may be asleep).
 */
@SuppressLint("InlinedApi") // Each newer constant is only used where the check above it allows.
enum class Haptic(private val current: Int, private val before34: Int) {
    /**
     * Another choice or another place, picked by hand: a paragraph tapped to be read, a voice,
     * a segment, a chapter to be saved.
     */
    Tick(HapticFeedbackConstants.SEGMENT_TICK, HapticFeedbackConstants.CLOCK_TICK),

    /** The same, passed one after another in one drag, where a full tick each would be a rattle. */
    Pass(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK, HapticFeedbackConstants.CLOCK_TICK),

    /** Something switched on and off by hand: playing, a voice's sample, what a key of the player opens, saving. */
    ToggleOn(HapticFeedbackConstants.TOGGLE_ON, HapticFeedbackConstants.CONTEXT_CLICK),
    ToggleOff(HapticFeedbackConstants.TOGGLE_OFF, HapticFeedbackConstants.CONTEXT_CLICK),

    /** Taken down, for what shows its result only later or elsewhere: a chapter to be saved, or deleted. */
    Confirm(HapticFeedbackConstants.CONFIRM, HapticFeedbackConstants.CONFIRM),

    /** What was asked cannot be done: a step past the end, a notice that something failed. */
    Reject(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.REJECT),
    ;

    internal val constant: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) current else before34
}

fun View.perform(haptic: Haptic) {
    performHapticFeedback(haptic.constant)
}

/** The screen's view, to play [Haptic]s on from a composable's event handlers. */
@Composable
fun rememberHaptics(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { haptic: Haptic -> view.perform(haptic) } }
}
