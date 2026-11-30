package com.example.nhentai.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Dark scrim behind the status bar.
 *
 * `enableEdgeToEdge(SystemBarStyle.auto(...))` is meant to tint the bar, but some
 * OEM skins (ColorOS included) replace the colour with their own theme and the
 * scrim silently vanishes, leaving the clock and signal icons on raw artwork.
 * Drawing it in Compose does not depend on the system honouring the request.
 *
 * The lower edge fades out so the scrim does not read as a hard band across the
 * top of the screen.
 */
@Composable
fun StatusBarScrim(
    modifier: Modifier = Modifier,
    color: Color = DefaultStatusBarScrim,
) {
    val barHeight = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }
    val totalHeight = barHeight + FADE_HEIGHT

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(
                Brush.verticalGradient(
                    // Solid across the bar, then transparent over the fade zone.
                    colorStops = arrayOf(
                        0f to color,
                        (barHeight / totalHeight).coerceIn(0f, 1f) to color,
                        1f to Color.Transparent,
                    ),
                ),
            ),
    )
}

/** Extra height below the bar over which the scrim fades out. */
private val FADE_HEIGHT = 12.dp

/**
 * 45% black. Enough to keep white status icons readable over a light cover,
 * light enough that artwork behind still reads as artwork.
 */
val DefaultStatusBarScrim = Color(0x73000000)
