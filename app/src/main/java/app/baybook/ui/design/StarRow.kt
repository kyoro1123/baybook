package app.baybook.ui.design

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.domain.model.Star
import app.baybook.ui.theme.Palette

/**
 * The seven stars, to choose one of; tapping the chosen one again chooses none. That one is solid,
 * the rest outlines, so which is chosen does not hang on telling colours apart.
 */
@Composable
fun StarRow(
    chosen: Star?,
    onChoose: (Star?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    // They share the width out, the first and the last star at its very ends.
    Row(modifier.outset(12.5.dp, 12.5.dp, bottom = 13.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Star.entries.forEach { star ->
            val name = stringResource(star.label)
            Box(
                Modifier
                    // Narrower where seven do not fit side by side.
                    .weight(1f, fill = false)
                    .size(44.dp)
                    .pressable(role = Role.RadioButton) {
                        haptic(Haptic.Tick)
                        onChoose(star.takeIf { it != chosen })
                    }
                    .semantics { contentDescription = name; selected = star == chosen },
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(star == chosen, animationSpec = tween(MOTION_MS), label = "star") { lit ->
                    Icon(
                        if (lit) Icons.Rounded.Star else Icons.Rounded.StarBorder, null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp).inked(Palette.Stars.getValue(star)),
                    )
                }
            }
        }
    }
}

/** Recolours what this draws; several colours go around it. */
private fun Modifier.inked(colours: List<Color>): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        // Around the star rather than across it: across, the outer colours only get its thin tips.
        val ink = Brush.sweepGradient(colours + colours.first())
        onDrawWithContent {
            drawContent()
            drawRect(ink, blendMode = BlendMode.SrcIn)
        }
    }

@get:StringRes
private val Star.label: Int
    get() = when (this) {
        Star.RED -> R.string.star_red
        Star.GOLD -> R.string.star_gold
        Star.GREEN -> R.string.star_green
        Star.BLUE -> R.string.star_blue
        Star.PURPLE -> R.string.star_purple
        Star.PINK -> R.string.star_pink
        Star.RAINBOW -> R.string.star_rainbow
    }
