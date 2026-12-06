package com.example.nhentai.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy

/**
 * Icon-only bottom navigation that fades and slides away as the user scrolls.
 *
 * Design notes:
 * - No labels. On a full-screen phone the text row cost ~24dp of height and the
 *   icons are distinctive enough on their own; the content descriptions keep the
 *   items accessible.
 * - The background is translucent with a soft blur-like gradient rather than a
 *   solid surface, so the artwork underneath stays visible while scrolling.
 * - [visibility] is a `0f..1f` fraction driven by [ChromeVisibility]: the bar
 *   slides down and fades out together, which reads as "getting out of the way"
 *   rather than blinking off.
 */
@Composable
fun BottomBar(
    currentDestination: NavDestination?,
    visibility: Float,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Height and alpha both track `visibility` directly.
    //
    // An intermediate `animateDpAsState` here animated twice — once in
    // ChromeVisibility and again locally — which made the bar lag behind the tab
    // row above it. `visibility` is already animated, so it is the single source
    // of truth. The component is also never removed from composition: an early
    // `return` at zero visibility is what made it pop rather than slide.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BottomBarHeight * visibility)
            .graphicsLayer { alpha = visibility },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                // Translucent scrim so content stays faintly visible behind the bar.
                .background(MaterialTheme.colorScheme.surface.copy(alpha = BAR_SCRIM_ALPHA))
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopLevelDestination.entries.forEach { topLevel ->
                val selected = currentDestination?.hierarchy
                    ?.any { it.route == topLevel.destination.route } == true

                BottomBarItem(
                    destination = topLevel,
                    selected = selected,
                    onClick = { onSelect(topLevel) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Fade the very top edge of the bar into the content above it, so the
        // bar has no hard seam against the artwork.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TOP_EDGE_FADE)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
    }
}

@Composable
private fun BottomBarItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The selected item is *filled*, not merely tinted.
    //
    // A colour change alone is easy to miss on a bar with no labels -- all four
    // glyphs sit on the same surface at the same size, and the eye reads a tint
    // difference as a rendering quirk before it reads it as a position. So the
    // shape changes too: the selected destination swaps its outlined glyph for the
    // filled variant -- see [TopLevelDestination.selectedIcon] -- and fills it with
    // `primary`.
    //
    // The fill is the icon's own interior, not a disc behind it. A quad is a
    // container, and a container says "this item is highlighted"; what was asked
    // for is that the *glyph itself* turns into the theme colour, which is what the
    // filled variant is for. It also means the bar needs no extra geometry: the
    // four items stay one size whether selected or not, so nothing shifts when the
    // selection moves.
    //
    // `animateColorAsState` rather than a snap: the bar itself slides and fades over
    // 280ms ([ChromeVisibility]), and a fill that appeared in one frame inside a bar
    // that is moving would read as two systems rather than one. The glyph swap is not
    // animated -- the two variants share a viewport and a silhouette, so a cross-fade
    // between them would only add mush.
    val tint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(SELECTION_FILL_MS),
        label = "bottomBarTint",
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 28.dp),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            // `destination.icon` is the outlined variant; the filled one is resolved
            // from the same enum so a destination added later cannot be selected
            // without also saying what it looks like selected.
            imageVector = if (selected) destination.selectedIcon else destination.icon,
            contentDescription = stringResource(destination.labelResId),
            tint = tint,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

private const val BAR_SCRIM_ALPHA = 0.82f
private const val SCROLL_FADE_MS = 220

/** How long the selection fill takes to settle. Matches the bar's own motion. */
private const val SELECTION_FILL_MS = 280

private val ICON_SIZE = 26.dp

private val TOP_EDGE_FADE = 12.dp
