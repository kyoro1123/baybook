package com.example.readio.ui.design

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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
 * A top bar in the current style: no slab across the screen, just round glass buttons
 * floating at the corners over a blur that fades out downward, with the title between.
 */
@Composable
fun GlassTopBar(
    title: String = "",
    subtitle: String? = null,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxWidth()
            .topBand(LocalHazeState.current)
            .statusBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(top = 6.dp, bottom = 14.dp),
    ) {
        Box(Modifier.align(Alignment.CenterStart)) { navigation?.invoke() }
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (title.isNotEmpty()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.SecondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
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

@Composable
fun BackButton(onClick: () -> Unit) {
    GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBackIos, "返回", onClick, iconOffset = 3.dp)
}

/**
 * A round glass button. Blurs what is behind it when it floats over content; inside a
 * card, pass `floating = false` for a filled circle instead.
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
    floating: Boolean = true,
    /** Optical correction for glyphs whose weight is off-centre, like a back chevron. */
    iconOffset: Dp = 0.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (floating) Modifier.glass(LocalHazeState.current, CircleShape)
                else Modifier.clip(CircleShape).background(Palette.TertiaryFill)
            )
            .pressable(enabled = enabled, label = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else Palette.TertiaryLabel,
            modifier = Modifier.size(size * 0.46f).offset(x = iconOffset),
        )
    }
}

/** A glass capsule holding a short label instead of a glyph — "Aa", "1.5×". */
@Composable
fun GlassTextButton(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .then(
                if (floating) Modifier.glass(LocalHazeState.current, CircleShape)
                else Modifier.clip(CircleShape).background(Palette.TertiaryFill)
            )
            .pressable(label = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 14.dp),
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
        ButtonKind.Tinted -> color.copy(alpha = if (enabled) 0.18f else 0.08f)
        ButtonKind.Plain -> Color.Transparent
    }
    val content = when {
        !enabled -> Palette.TertiaryLabel
        kind == ButtonKind.Filled -> Color.White
        else -> color
    }
    Box(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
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
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
            label = "thumb",
        )
        if (selected in options.indices) {
            Box(
                Modifier
                    .offset { IntOffset(offset.roundToPx(), 0) }
                    .width(width)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF636366)),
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
 * an optional note below. The card is in the content, so it is a [card], not live glass.
 */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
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
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp)), content = content)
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
                size = 32.dp,
                tint = Palette.SecondaryLabel,
                floating = false,
            )
        }
    }
}
