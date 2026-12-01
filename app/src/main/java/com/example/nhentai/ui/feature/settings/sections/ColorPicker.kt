package com.example.nhentai.ui.feature.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.nhentai.R

/**
 * A colour swatch: the whole of the accent picker.
 *
 * Six fixed options rather than a free colour picker. The palette derives every
 * other colour from whichever one is chosen, so the range of outcomes is already
 * large -- and a handful of choices that are known to work beats an unbounded
 * control that invites hunting for a shade the derivation handles badly.
 */
@Composable
fun ColorSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = CircleShape,
            )
            .pointerInput(onClick) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = stringResource(R.string.cd_selected),
                // Chosen from the swatch's own brightness, so the tick is visible
                // on a dark swatch and on a light one.
                tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * The accents offered.
 *
 * Each is a mid-tone rather than a bright one: the light and dark schemes both
 * derive from it by moving luminance, and a colour already near white or black has
 * little room to move in one of the two directions.
 */
val PresetAccents: List<Color> = listOf(
    Color(0xFFED2553), // the app's own pink
    Color(0xFF6750A4), // purple
    Color(0xFF00639B), // blue
    Color(0xFF00696E), // teal
    Color(0xFF2E6C3F), // green
    Color(0xFF8B5000), // amber
)
