package app.baybook.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.ui.theme.Palette

// ── Bars ──────────────────────────────────────────────────────────────────────

/**
 * The top bar: a floating capsule of smoked glass under the status bar — a [panel], the
 * same as the reader's player, so a screen has one kind of floating thing rather than a band
 * at the top and an island at the bottom. Without a title there is nothing for a long
 * capsule to hold, so the back button and the actions each float as a small panel.
 *
 * [onTitleClick] makes the title a control — in the reader it is the way to the chapter
 * list, since "where am I" and "go somewhere else" are the same question.
 *
 * [quiet] lets the bar step back while the reader is listening. A titled bar draws in
 * to a short pill around the title alone: fading the glass away left the title bare
 * over the scrolling page, two lines of text printed on top of each other. The buttons
 * and the subtitle go; the first touch on what is left ([onWake]) brings them back
 * rather than landing on a button nobody could see.
 */
@Composable
fun GlassTopBar(
    title: String = "",
    subtitle: String? = null,
    /** Said after [subtitle] and never cut short, however long the subtitle: a position. */
    subtitleEnd: String? = null,
    navigation: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    /** What tapping the title does, for TalkBack: "Chapters". */
    titleClickLabel: String? = null,
    quiet: Boolean = false,
    onWake: () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val presence by animateFloatAsState(
        targetValue = if (quiet) 0f else 1f,
        animationSpec = tween(AMBIENT_MOTION_MS),
        label = "bar",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = PanelInset)
            .padding(top = 4.dp, bottom = 4.dp),
    ) {
        if (title.isEmpty()) {
            // No title, nothing for a long capsule to hold: each control floats as its own
            // small panel — the back button a circle in one corner, actions a capsule in
            // the other. A full-width bar around one button looked like a strip of
            // button that mostly did nothing when pressed.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (navigation != null) {
                    Box(
                        Modifier
                            .size(SmallPanel)
                            .graphicsLayer { alpha = presence }
                            .panel(LocalHazeState.current, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { navigation() }
                }
                Spacer(Modifier.weight(1f))
                if (actions != null) {
                    Row(
                        Modifier
                            .height(SmallPanel)
                            .graphicsLayer { alpha = presence }
                            .panel(LocalHazeState.current, CircleShape)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
            if (quiet) WakeArea(Modifier.matchParentSize(), onWake)
        } else {
            var barWidth by remember { mutableIntStateOf(0) }
            var titleWidth by remember { mutableIntStateOf(0) }
            // How far each side of the glass draws in: all the way to the title's own
            // width plus a margin when quiet, nothing when awake.
            val inset = with(LocalDensity.current) {
                val pill = titleWidth + (PillMargin * 2).roundToPx()
                (((barWidth - pill) / 2).coerceAtLeast(0) * (1f - presence)).toDp()
            }
            // At least 56dp, and taller when a large system font needs it: fixed, the
            // title and the chapter line under it were clipped at the bottom.
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).onSizeChanged { barWidth = it.width }) {
                val glass = Modifier
                    .matchParentSize()
                    .padding(horizontal = inset, vertical = PillShrink * (1f - presence))
                Box(glass.panel(LocalHazeState.current))
                BarContent(title, subtitle, subtitleEnd, navigation, onTitleClick, titleClickLabel, presence, quiet, { titleWidth = it }, actions)
                if (quiet) WakeArea(glass, onWake)
            }
        }
    }
}

/**
 * The top bar while searching: the field is a capsule of the same glass, the way out a
 * small panel beside it. The field
 * takes the keyboard as it appears, so one tap on the magnifier is enough to type.
 */
@Composable
fun GlassSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Only when the field first opens. Coming back from a book found through it, the
    // results are what is wanted, not the keyboard over them.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            focus.requestFocus()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = PanelInset)
            .padding(top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(SmallPanel)
                .panel(LocalHazeState.current, CircleShape)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Palette.SecondaryLabel, modifier = Modifier.size(20.dp))
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Label),
                cursorBrush = SolidColor(Palette.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp).focusRequester(focus),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Palette.TertiaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        field()
                    }
                },
            )
            // The clear button fades in with the first letter and out with the last.
            AnimatedVisibility(query.isNotEmpty(), enter = fadeIn(tween(MOTION_MS)), exit = fadeOut(tween(MOTION_MS))) {
                GlassIconButton(
                    Icons.Rounded.Close, stringResource(R.string.clear), { onQuery("") },
                    size = 40.dp, tint = Palette.SecondaryLabel, iconSize = 18.dp,
                )
            }
        }
        // A word, not a second cross: next to the one that clears the field they were easy
        // to mistake for each other.
        Box(
            Modifier
                .height(SmallPanel)
                .panel(LocalHazeState.current, CircleShape)
                .pressable(onClick = onClose)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.cancel), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** While the bar is quiet, a touch on it only wakes it: its buttons are not there to press. */
@Composable
private fun WakeArea(modifier: Modifier, onWake: () -> Unit) {
    Box(modifier.clickable(interactionSource = null, indication = null, onClickLabel = stringResource(R.string.show_controls), onClick = onWake))
}

/** Room either side of the title in the quiet pill. */
private val PillMargin = 20.dp

/** How much shorter the quiet pill is at top and bottom: 56dp becomes 40dp. */
private val PillShrink = 8.dp

/** A standalone control's panel: just larger than its 44dp button, so the whole disc is the button. */
private val SmallPanel = 48.dp

@Composable
private fun BarContent(
    title: String,
    subtitle: String?,
    subtitleEnd: String?,
    navigation: (@Composable () -> Unit)?,
    onTitleClick: (() -> Unit)?,
    titleClickLabel: String?,
    presence: Float,
    quiet: Boolean,
    onTitleWidth: (Int) -> Unit,
    actions: (@Composable RowScope.() -> Unit)?,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp)) {
        Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = presence }) {
            navigation?.invoke()
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp)
                .then(
                    if (onTitleClick != null) Modifier.pressable(label = titleClickLabel, onClick = onTitleClick)
                    else Modifier
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (title.isNotEmpty()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .onSizeChanged { onTitleWidth(it.width) }
                        .graphicsLayer { alpha = 0.75f + 0.25f * presence },
                )
            }
            // Folds away rather than only fading, so the title settles into the middle of
            // the shorter pill.
            AnimatedVisibility(
                visible = !(subtitle.isNullOrEmpty() && subtitleEnd.isNullOrEmpty()) && !quiet,
                // In step with the bar's own dimming.
                enter = fadeIn(tween(AMBIENT_MOTION_MS)) + expandVertically(tween(AMBIENT_MOTION_MS)),
                exit = fadeOut(tween(AMBIENT_MOTION_MS)) + shrinkVertically(tween(AMBIENT_MOTION_MS)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.SecondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (!subtitleEnd.isNullOrEmpty()) {
                        Text(
                            if (subtitle.isNullOrEmpty()) subtitleEnd else " · $subtitleEnd",
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.SecondaryLabel,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (onTitleClick != null) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown, null,
                            tint = Palette.SecondaryLabel,
                            modifier = Modifier.padding(start = 2.dp).size(16.dp),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = presence },
            verticalAlignment = Alignment.CenterVertically,
        ) { actions?.invoke(this) }
    }
}

/** The title that sits in the scroll, as iOS does, rather than in the bar. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier, inset: Dp = 20.dp) {
    Text(
        text,
        style = MaterialTheme.typography.displaySmall,
        modifier = modifier.padding(horizontal = inset).padding(top = 4.dp, bottom = 8.dp),
    )
}

/**
 * Back. ArrowBackIosNew rather than ArrowBackIos: the older glyph sits off-centre in its
 * own box and needed a hand-tuned nudge, which drifted as soon as the rounded variant
 * was swapped in. This one is centred as drawn, so the button needs no correction.
 */
@Composable
fun BackButton(onClick: () -> Unit) {
    GlassIconButton(Icons.Rounded.ArrowBackIosNew, stringResource(R.string.back), onClick, iconSize = 20.dp)
}

/**
 * A round icon button. Bare by default — a glyph in a bar. [filled] rings it with a
 * hairline in the glyph's colour, as the player draws its translate button, for buttons
 * that sit inside a list.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    tint: Color = Palette.Label,
    filled: Boolean = false,
    iconSize: Dp = if (filled) size * 0.56f else 24.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(if (filled) Modifier.border(1.dp, tint.copy(alpha = OUTLINE_ALPHA), CircleShape) else Modifier)
            .pressable(enabled = enabled, label = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else Palette.TertiaryLabel,
            modifier = Modifier.size(iconSize),
        )
    }
}

// ── Buttons ───────────────────────────────────────────────────────────────────

/**
 * Filled: the one primary action on a surface. Tinted: an amber outline. Destructive: the
 * same outline in red — never filled, since a destructive action is never the primary one
 * (a solid button gets pressed without being read).
 */
enum class ButtonKind { Filled, Tinted, Destructive }

/** The one button shape, a capsule like everything round on the player; see [ButtonKind]. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Filled,
    enabled: Boolean = true,
) {
    val outlined = kind != ButtonKind.Filled
    val tone = if (kind == ButtonKind.Destructive) Palette.Destructive else Palette.Accent
    val container = when {
        outlined -> Color.Transparent
        enabled -> Palette.Accent
        else -> Palette.TertiaryFill
    }
    val content = when {
        !enabled -> Palette.TertiaryLabel
        kind == ButtonKind.Filled -> Palette.OnAccent
        else -> tone
    }
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(container)
            .then(
                if (outlined) {
                    Modifier.border(1.dp, (if (enabled) tone else Palette.TertiaryLabel).copy(alpha = OUTLINE_ALPHA), CircleShape)
                } else Modifier
            )
            .pressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center)
    }
}

// ── Choice ────────────────────────────────────────────────────────────────────

/**
 * A segmented control drawn in the panel's language: a hairline capsule for the track and
 * an outlined capsule that slides to the choice, the same ring the player puts round its
 * translate button. No grey slabs: on smoked glass a solid fill reads as a different
 * material. Labels never move; only the ring does, and the chosen label is the bright one.
 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .border(1.dp, Palette.GlassEdge, CircleShape)
            .padding(3.dp),
    ) {
        val width = maxWidth / options.size
        val offset by animateDpAsState(
            targetValue = width * selected.coerceIn(0, options.lastIndex),
            animationSpec = tween(MOTION_MS),
            label = "thumb",
        )
        if (selected in options.indices) {
            Box(
                Modifier
                    .offset { IntOffset(offset.roundToPx(), 0) }
                    .width(width)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Palette.TertiaryFill)
                    .border(1.dp, Palette.SecondaryLabel.copy(alpha = OUTLINE_ALPHA), CircleShape),
            )
        }
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .pressable(role = Role.Tab) {
                            if (index != selected) haptic(Haptic.Tick)
                            onSelect(index)
                        }
                        .semantics { this.selected = index == selected },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                        ),
                        color = if (index == selected) Palette.Label else Palette.SecondaryLabel,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** − | + in one outlined capsule, the same ring as the other controls on glass. */
@Composable
fun Stepper(
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    canDecrease: Boolean,
    canIncrease: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .height(36.dp)
            .clip(CircleShape)
            .border(1.dp, Palette.SecondaryLabel.copy(alpha = OUTLINE_ALPHA), CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepHalf(Icons.Rounded.Remove, stringResource(R.string.decrease), canDecrease, onDecrease)
        Box(Modifier.width(0.5.dp).height(18.dp).background(Palette.Separator))
        StepHalf(Icons.Rounded.Add, stringResource(R.string.increase), canIncrease, onIncrease)
    }
}

/**
 * One half of the stepper. At the end of the range it still answers a press, with the
 * "cannot" feedback, so the limit is felt without looking; it only reads as disabled.
 */
@Composable
private fun StepHalf(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    Box(
        Modifier
            .width(46.dp)
            .fillMaxHeight()
            .pressable(label = label) {
                if (enabled) {
                    haptic(Haptic.Tick)
                    onClick()
                } else {
                    haptic(Haptic.Reject)
                }
            }
            .semantics {
                contentDescription = label
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, null,
            tint = if (enabled) Palette.Label else Palette.TertiaryLabel,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * "This one": the tick at the end of a row in a single-choice list, and nothing else. It
 * fades out of one row as it fades into the next, in a fixed slot so the row never shifts.
 */
@Composable
fun ChosenTick(chosen: Boolean) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(chosen, enter = fadeIn(tween(MOTION_MS)), exit = fadeOut(tween(MOTION_MS))) {
            Icon(Icons.Rounded.Check, stringResource(R.string.chosen), tint = Palette.Accent, modifier = Modifier.size(20.dp))
        }
    }
}

// ── Grouped lists ─────────────────────────────────────────────────────────────

/**
 * A group: a caption above, rows inside one hairline outline, an optional note below.
 * Only the outline, as the player's panel shows over an empty page: a lighter card would
 * be a second material, and inside a sheet a card on a panel is a box in a box.
 */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    /** No card: for a control that is its own container, like a segmented control. */
    bare: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = PanelInset)) {
        if (header != null) {
            Text(
                header,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.SecondaryLabel,
                modifier = Modifier.padding(start = 16.dp, top = 26.dp, bottom = 7.dp),
            )
        } else {
            Spacer(Modifier.height(20.dp))
        }
        Column(
            if (bare) Modifier.fillMaxWidth()
            else Modifier.fillMaxWidth().clip(SectionShape).border(1.dp, Palette.GlassEdge, SectionShape),
            content = content,
        )
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.SecondaryLabel,
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 7.dp),
            )
        }
    }
}

/** The hairline between rows, inset to where the text starts. */
@Composable
fun RowDivider(inset: Dp = 16.dp) {
    Box(
        Modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Palette.Separator)
    )
}

/** One row. [onClick] makes it pressable; [enabled] false greys it out and ignores taps. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    value: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.pressable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) Palette.Label else Palette.TertiaryLabel,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = Palette.SecondaryLabel, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/** A section card's corner: the panel's family, scaled down for a card that holds rows. */
private val SectionShape = RoundedCornerShape(20.dp)

/** How strongly a control's ring shows: a little under the player's translate button. */
private const val OUTLINE_ALPHA = 0.6f
