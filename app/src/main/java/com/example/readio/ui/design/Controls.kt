package com.example.readio.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.readio.ui.theme.Palette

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
    navigation: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    quiet: Boolean = false,
    onWake: () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val presence by animateFloatAsState(
        targetValue = if (quiet) 0f else 1f,
        animationSpec = tween(if (quiet) 600 else 200),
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
            Box(Modifier.fillMaxWidth().height(56.dp).onSizeChanged { barWidth = it.width }) {
                val glass = Modifier
                    .matchParentSize()
                    .padding(horizontal = inset, vertical = PillShrink * (1f - presence))
                Box(glass.panel(LocalHazeState.current))
                BarContent(title, subtitle, navigation, onTitleClick, presence, quiet, { titleWidth = it }, actions)
                if (quiet) WakeArea(glass, onWake)
            }
        }
    }
}

/** While the bar is quiet, a touch on it only wakes it: its buttons are not there to press. */
@Composable
private fun WakeArea(modifier: Modifier, onWake: () -> Unit) {
    Box(modifier.clickable(interactionSource = null, indication = null, onClickLabel = "显示工具栏", onClick = onWake))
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
    navigation: (@Composable () -> Unit)?,
    onTitleClick: (() -> Unit)?,
    presence: Float,
    quiet: Boolean,
    onTitleWidth: (Int) -> Unit,
    actions: (@Composable RowScope.() -> Unit)?,
) {
    Box(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = presence }) {
            navigation?.invoke()
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (onTitleClick != null) Modifier.pressable(label = "章节", onClick = onTitleClick)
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
                visible = !subtitle.isNullOrEmpty() && !quiet,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(400)) + shrinkVertically(tween(400)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subtitle.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.SecondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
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
    GlassIconButton(Icons.Rounded.ArrowBackIosNew, "返回", onClick, iconSize = 20.dp)
}

/**
 * A round icon button. Bare by default — a glyph in a bar, with a circle of light only
 * while pressed. [filled] gives it a quiet disc, for buttons that sit inside a card.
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
            .then(if (filled) Modifier.background(Palette.TertiaryFill) else Modifier)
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

/** A short label in place of a glyph — "Aa", "1.5×" — bare, like the icon buttons. */
@Composable
fun GlassTextButton(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .widthIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .pressable(label = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

// ── Buttons ───────────────────────────────────────────────────────────────────

enum class ButtonKind { Filled, Tinted, Plain }

/**
 * The one button shape. Filled for the single primary action on a surface, tinted for
 * the rest, plain for "cancel"-weight choices. [color] turns any of them destructive.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Filled,
    color: Color = Palette.Accent,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val container = when (kind) {
        ButtonKind.Filled -> if (enabled) color else Palette.TertiaryFill
        ButtonKind.Tinted -> color.copy(alpha = if (enabled) 0.16f else 0.08f)
        ButtonKind.Plain -> Color.Transparent
    }
    val content = when {
        !enabled -> Palette.TertiaryLabel
        kind == ButtonKind.Filled -> if (color == Palette.Accent) Palette.OnAccent else Color.White
        else -> color
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .pressable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = content, strokeWidth = 2.dp)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center)
        }
    }
}

// ── Choice ────────────────────────────────────────────────────────────────────

/**
 * iOS's segmented control: a recessed track with a raised thumb that slides to the
 * choice. Labels never move; only the thumb does.
 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Palette.TertiaryFill)
            .padding(2.dp),
    ) {
        val width = maxWidth / options.size
        val offset by animateDpAsState(
            targetValue = width * selected.coerceIn(0, options.lastIndex),
            animationSpec = tween(200),
            label = "thumb",
        )
        if (selected in options.indices) {
            Box(
                Modifier
                    .offset { IntOffset(offset.roundToPx(), 0) }
                    .width(width)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.Fill),
            )
        }
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressable(role = Role.Tab) { onSelect(index) }
                        .semantics { this.selected = index == selected },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** − | + in one recessed capsule, as iOS draws a stepper. */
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
            .height(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Palette.TertiaryFill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepHalf(Icons.Rounded.Remove, "减小", canDecrease, onDecrease)
        Box(Modifier.width(0.5.dp).height(18.dp).background(Palette.Separator))
        StepHalf(Icons.Rounded.Add, "增大", canIncrease, onIncrease)
    }
}

@Composable
private fun StepHalf(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(46.dp)
            .fillMaxHeight()
            .pressable(enabled = enabled, label = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, null,
            tint = if (enabled) Palette.Label else Palette.TertiaryLabel,
            modifier = Modifier.size(18.dp),
        )
    }
}

// ── Grouped lists ─────────────────────────────────────────────────────────────

/**
 * An inset group, as iOS settings draws one: a caption above, a rounded card of rows,
 * an optional note below. The card is in the content, so it is a [card], not live glass —
 * but it takes the panel's generous corner and hairline edge, so solid and floating
 * surfaces read as one family.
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
            else Modifier.fillMaxWidth().card(SectionShape).border(1.dp, Palette.GlassEdge, SectionShape),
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

/**
 * One row. [onClick] makes it pressable; [chevron] says it leads somewhere. Titles are
 * coloured only to mean something — accent for an action, red for a destructive one.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleColor: Color = Palette.Label,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    value: String? = null,
    chevron: Boolean = false,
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
                color = if (enabled) titleColor else Palette.TertiaryLabel,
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
        if (chevron) {
            Icon(Icons.Rounded.ChevronRight, null, tint = Palette.TertiaryLabel, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * A labelled text field inside a grouped card. Commits when focus leaves or Done is
 * pressed; the stored value stays the single source of truth.
 */
@Composable
fun FieldRow(
    label: String,
    value: String,
    placeholder: String,
    onCommit: (String) -> Unit,
    secret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Uri,
) {
    var draft by remember(value) { mutableStateOf(value) }
    var revealed by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(92.dp),
            maxLines = 1,
        )
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            if (draft.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Palette.TertiaryLabel, maxLines = 1)
            }
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Label),
                cursorBrush = SolidColor(Palette.Accent),
                visualTransformation =
                    if (!secret || revealed) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (hadFocus && !state.isFocused && draft != value) onCommit(draft)
                        hadFocus = state.isFocused
                    },
            )
        }
        if (secret) {
            GlassIconButton(
                if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                if (revealed) "隐藏" else "显示",
                onClick = { revealed = !revealed },
                size = 40.dp,
                iconSize = 20.dp,
                tint = Palette.SecondaryLabel,
            )
        }
    }
}

/** A section card's corner: the panel's family, scaled down for a card that holds rows. */
private val SectionShape = RoundedCornerShape(20.dp)
