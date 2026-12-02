package com.example.nhentai.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The round, floating action button used in a screen's top corner.
 *
 * One definition shared by Home's filter/search entry points and the search
 * screen's query toggle, so the two never drift apart: a circle that is 48dp on
 * one screen and 52dp on another reads as two different controls rather than as
 * the same one.
 *
 * The height, in dp, this occupies is reported upward so a grid can reserve
 * exactly what it takes rather than a guess at it. The reported value is
 * [topOffset] *plus* the button's own diameter -- i.e. how far down the button's
 * lower edge lands from the top of the content -- because that is the number a
 * caller reserving space under it needs.
 *
 * @param visibility 1f = fully shown, 0f = scrolled away. Sliding up and fading
 *   out together, driven by whatever fraction the bottom bar uses, so the two move
 *   as one system rather than as two controls that happen to animate at the same
 *   time.
 * @param topOffset Air between the top of the content and the button.
 */
@Composable
fun RoundActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visibility: Float = 1f,
    topOffset: Dp = 0.dp,
    onHeightChanged: (Dp) -> Unit = {},
    /** Draws a small accent dot when the control has something to report. */
    showBadge: Boolean = false,
) {
    val density = LocalDensity.current

    var measuredHeight by remember { mutableStateOf(0.dp) }

    // A small overshoot sends it just past the screen edge so no sliver is left
    // hanging under the status bar once it is fully hidden.
    val slide = with(density) { (RoundActionDefaults.ButtonSize + RoundActionDefaults.SlideOvershoot).toPx() }
    val translation = -slide * (1f - visibility.coerceIn(0f, 1f))

    Box(modifier = modifier.padding(top = topOffset)) {
        Surface(
            modifier = Modifier
                .size(RoundActionDefaults.ButtonSize)
                .graphicsLayer {
                    translationY = translation
                    alpha = visibility.coerceIn(0f, 1f)
                }
                .onSizeChanged { size ->
                    val height = with(density) { size.height.toDp() } + topOffset
                    if (height != measuredHeight) {
                        measuredHeight = height
                        onHeightChanged(height)
                    }
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = RoundActionDefaults.SurfaceAlpha),
            tonalElevation = RoundActionDefaults.TonalElevation,
            shadowElevation = RoundActionDefaults.ShadowElevation,
        ) {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        // A circular ripple would be clipped to the square bounds
                        // of this box; an unbounded one spills past the circle's
                        // edge, which is what makes it read as a circle.
                        indication = androidx.compose.material3.ripple(
                            bounded = false,
                            radius = RoundActionDefaults.ButtonSize / 2,
                        ),
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    imageVector = icon,
                    // On the Icon rather than in a `semantics` block on the
                    // clickable: `clickable` merges its descendants' semantics,
                    // and a description set on the same node that carries the
                    // click action is what the service reads. Setting it as a
                    // separate layer produced an undescribed button (`NAF`),
                    // which reads as "button" and nothing else.
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(RoundActionDefaults.IconSize),
                )
            }
        }

        // Drawn outside the button's surface so it is not clipped by the circle.
        if (showBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer { alpha = visibility.coerceIn(0f, 1f) }
                    .size(RoundActionDefaults.BadgeSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * Geometry and styling of [RoundActionButton].
 *
 * Public because the search screen has to line its own row up with the same
 * numbers -- two copies of "48dp plus a 10dp gap" is exactly the pair that drifts
 * apart the first time one of them is retuned.
 */
object RoundActionDefaults {

    /** Diameter of a round button: the minimum touch target. */
    val ButtonSize: Dp = 48.dp

    /** Icon size inside it; leaves a comfortable ring of surface. */
    val IconSize: Dp = 22.dp

    /** Diameter of the "something to report" dot. */
    val BadgeSize: Dp = 10.dp

    /**
     * How far past its own height the button travels when hidden.
     *
     * Without this the control stops exactly at its resting top edge, leaving a
     * hairline of the circle under the status bar. A few dp of overshoot sends it
     * cleanly off screen; the slide is short enough that the extra distance is not
     * perceptible.
     */
    val SlideOvershoot: Dp = 8.dp

    /**
     * Opacity of the button's surface.
     *
     * Nearly opaque, matching the page bar and the floating pills: enough of the
     * artwork shows through that the button feels attached to the page rather than
     * pasted on, while the glyph stays legible over a light cover.
     */
    const val SurfaceAlpha: Float = 0.94f

    val TonalElevation: Dp = 3.dp
    val ShadowElevation: Dp = 6.dp
}
