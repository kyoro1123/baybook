package com.example.readio.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The heading over a group of settings.
 *
 * There were three of these, one per screen, under two names and in three different
 * styles — one grey, one in the accent colour, one with its own padding parameters. A
 * heading that looks different on each screen is not a heading, it is decoration, and
 * the reader has to work out the hierarchy again on arrival.
 *
 * Set in the tracked-out label style, which exists for exactly this: small, spaced, and
 * quiet enough that the group it names stays louder than the name.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}

/** One arrow, one description. Three screens were spelling it out separately. */
@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
    }
}
