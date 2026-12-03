package com.example.nhentai.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
 *
 * # Why visibility is an alpha ramp rather than a conditional
 *
 * The reader's immersive mode hides the system bars, and a tint whose only job is
 * to keep the clock readable has nothing left to do once the clock is gone. It
 * used to be removed by not composing it at all, which vanished in a single frame
 * -- while the bars behind it were being animated away by the system, so the two
 * halves of the same transition disagreed.
 *
 * Staying composed and ramping [alpha] instead means the scrim leaves over the
 * same beat as the bars, and the layout never changes size: the node keeps its
 * height while invisible, so nothing below it re-measures at the moment the
 * transition starts.
 *
 * # Why it is still drawn when hidden
 *
 * `animateFloatAsState` needs a composed node to animate *from*. Unmounting on
 * `visible == false` would leave nothing to fade out, which is the same mistake
 * `TopBannerHost` documents at length. The cost of keeping it is one transparent
 * box of status-bar height with no draw commands.
 */
@Composable
fun StatusBarScrim(
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    color: Color = DefaultStatusBarScrim,
) {
    val barHeight = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }
    val totalHeight = barHeight + FADE_HEIGHT

    // Slightly slower leaving than arriving: disappearing under the user's tap is
    // fine, but snapping back to full opacity the instant they tap again reads as
    // a flash. The two durations are the same shape as the banner's own
    // enter/exit pair, for the same reason.
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (visible) SCRIM_FADE_IN_MILLIS else SCRIM_FADE_OUT_MILLIS,
        ),
        label = "statusBarScrimAlpha",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .alpha(alpha)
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

/** Coming back after the bars return; matches the banner's entrance. */
private const val SCRIM_FADE_IN_MILLIS = 220

/** Leaving alongside them; the exit is the half the eye notices. */
private const val SCRIM_FADE_OUT_MILLIS = 180

/**
 * 45% black. Enough to keep white status icons readable over a light cover,
 * light enough that artwork behind still reads as artwork.
 */
val DefaultStatusBarScrim = Color(0x73000000)
