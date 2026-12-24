package app.baybook.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.baybook.R
import app.baybook.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * A sheet that rises over the screen as a floating [panel]: inset from the sides and
 * bottom, rounded all round — the same object as the reader's player, only taller, and in
 * thicker glass, so that the page is light and shade behind the list and never words.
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
        scrimColor = Palette.Scrim,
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
                .padding(top = PanelInset)
                .navigationBarsPadding()
                .padding(horizontal = PanelInset)
                .padding(bottom = PanelInset)
                .fillMaxWidth()
                .panel(style = GlassStyle.Thick),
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
                    modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp),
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

// ── Alerts ────────────────────────────────────────────────────────────────────

/**
 * A decision, in iOS's alert shape: centred, narrow, the question in bold and the
 * consequence beneath it, then two buttons parted by hairlines: leave it, or go ahead.
 * Going ahead always destroys something here, so [confirm] is red.
 */
@Composable
fun GlassAlert(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(min = 270.dp, max = 320.dp)
                .panel(style = GlassStyle.Thick),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 20.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.Label.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                )
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Palette.Separator))
            Row(Modifier.fillMaxWidth().height(48.dp)) {
                AlertButton(stringResource(R.string.cancel), Palette.Accent, FontWeight.Normal, onDismiss)
                Box(Modifier.width(0.5.dp).fillMaxHeight().background(Palette.Separator))
                AlertButton(confirm, Palette.Destructive, FontWeight.SemiBold) { onDismiss(); onConfirm() }
            }
        }
    }
}

/** Fills its half of the row: sized to its text, the label would sit at the top of it. */
@Composable
private fun RowScope.AlertButton(label: String, color: Color, weight: FontWeight, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).fillMaxHeight().pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = weight), color = color)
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

    AboveBottomBar(visible = message != null, padding) { shown?.let { Notice(it) } }
}

/**
 * An offer to undo what the reader just did, in the notice's place and shape but the whole
 * of it a button, so its words are amber. Ignored, it leaves by itself like a notice does.
 */
@Composable
fun BoxScope.OfferOverlay(visible: Boolean, text: String, icon: ImageVector, onAccept: () -> Unit, padding: PaddingValues) {
    AboveBottomBar(visible, padding) {
        Row(
            Modifier
                .widthIn(max = 360.dp)
                .panel(RoundedCornerShape(24.dp))
                .pressable(enabled = visible, onClick = onAccept)
                .heightIn(min = 48.dp)
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Palette.Accent)
        }
    }
}

@Composable
private fun BoxScope.AboveBottomBar(visible: Boolean, padding: PaddingValues, content: @Composable () -> Unit) {
    val bottomBar = padding.calculateBottomPadding()
    AnimatedVisibility(
        visible = visible,
        enter = panelEnter(fromTop = false),
        exit = panelExit(toTop = false),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .then(if (bottomBar > 0.dp) Modifier.padding(bottom = bottomBar) else Modifier.navigationBarsPadding())
            .padding(bottom = 12.dp, start = PanelInset, end = PanelInset),
    ) { content() }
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
private const val SHEET_MAX_FRACTION = 0.85f

/** Long enough to read a sentence, short enough not to become part of the furniture. */
private const val DWELL_MS = 2800L
