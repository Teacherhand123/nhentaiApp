package com.example.nhentai.ui.feature.detail.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind

/**
 * A single tag pill, tinted by kind so artists and parodies stand out from the
 * long tail of descriptive tags.
 *
 * @param selected true while this tag is part of a multi-tag selection. The pill
 *   keeps its kind's tint -- which is what identifies *what kind of tag* it is --
 *   and gains a theme-accent ring around it instead of changing colour, so a
 *   selected chip is still readable as the tag it was.
 * @param onLongClick starts (or extends) a multi-tag selection. Null on screens
 *   that do not offer one.
 */
@Composable
fun TagChip(
    tag: Tag,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    val accent = MaterialTheme.colorScheme.primary

    // Animated rather than switched, because this is drawn on a long press whose
    // result the user is looking for: a ring that appears over a couple of frames
    // is read as "that registered", where an instant one can be missed entirely
    // while the finger is still down.
    val ringAlpha by animateColorAsState(
        targetValue = if (selected) accent else Color.Transparent,
        label = "tagSelectionRing",
    )

    Text(
        text = tag.name,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .background(tag.type.chipColor())
            // The outline is drawn with `drawBehind` at the same 8dp radius as the
            // clip, so it follows the pill exactly. A `border` modifier inside the
            // clip would have half its stroke trimmed away; outside it, the pill's
            // own background would be inset instead -- either way the chip would
            // change size as it was selected, and a row of chips would reflow
            // under the finger.
            .drawBehind {
                if (ringAlpha.alpha > 0f) {
                    drawRoundRect(
                        color = ringAlpha,
                        style = Stroke(width = RING_WIDTH.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            x = RING_RADIUS.toPx(),
                            y = RING_RADIUS.toPx(),
                        ),
                    )
                }
            }
            // `combinedClickable`, not `clickable` twice: one gesture detector owns
            // both, so a long press cannot also report a tap when the finger lifts.
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Stroke width of the selection ring, drawn inside the pill's own bounds. */
private val RING_WIDTH = 2.dp

/** Matches the pill's own corner radius, so the ring traces its edge. */
private val RING_RADIUS = 8.dp

private fun TagKind.chipColor(): Color = when (this) {
    TagKind.ARTIST, TagKind.GROUP -> Color(0x33ED2553)
    TagKind.PARODY, TagKind.CHARACTER -> Color(0x33673AB7)
    TagKind.CATEGORY, TagKind.LANGUAGE -> Color(0x33007A6E)
    TagKind.TAG, TagKind.UNKNOWN -> Color(0x1F888888)
}
