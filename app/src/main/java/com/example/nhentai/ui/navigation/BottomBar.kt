package com.example.nhentai.ui.navigation

import androidx.compose.animation.core.animateDpAsState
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
    val tint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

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
            imageVector = destination.icon,
            contentDescription = stringResource(destination.labelResId),
            tint = tint,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

private const val BAR_SCRIM_ALPHA = 0.82f
private const val SCROLL_FADE_MS = 220
private val ICON_SIZE = 26.dp
private val TOP_EDGE_FADE = 12.dp
