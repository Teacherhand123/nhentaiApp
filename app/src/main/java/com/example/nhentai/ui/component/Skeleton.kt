package com.example.nhentai.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Shared pieces for the loading skeletons.
 *
 * Both screens that draw one -- the gallery detail and the gallery grid -- need the
 * same three things: a delay before the blocks appear, a way to draw a single block,
 * and the delay's value. They live here rather than in either screen so the two
 * cannot drift apart: a skeleton that shows up after 200ms on one screen and 300ms
 * on the other reads as two apps rather than as one that is loading.
 */

/**
 * How long a loading state waits before it shows its skeleton.
 *
 * The whole point of the delay is to make the skeleton invisible in the common
 * case: if the data arrives inside this window the user sees the real content and
 * no grey blocks at all, which is what these screens did before skeletons existed
 * and what they should keep doing whenever the network is not the problem.
 *
 * A skeleton drawn immediately would be visible on every fast load and replaced a
 * frame later -- a flash of grey that is *more* distracting than the emptiness it
 * was meant to cover.
 *
 * 200ms is the usual threshold for "did that just happen?". Shorter and a merely
 * slow load flashes blocks that are gone before they are read; longer and the blank
 * area starts to feel like a fault before the skeleton corrects it.
 *
 * One value for every screen. The screens feel like one app partly because their
 * loading states take the same beat; tuning this per screen would undo that.
 */
const val SKELETON_DELAY_MS = 200L

/**
 * True once [delayMs] has elapsed since the first composition.
 *
 * The timer restarts whenever this leaves the composition and comes back -- a
 * retry after failure, or switching tabs away and returning -- so a skeleton the
 * user has already seen is not flashed again while the second attempt is still
 * within its window.
 *
 * Returns a plain `Boolean` rather than exposing the state holder because that is
 * all any caller does with it: branch on it.
 */
@Composable
fun rememberSkeletonVisible(delayMs: Long = SKELETON_DELAY_MS): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        visible = true
    }
    return visible
}

/**
 * One rounded rectangle. The only drawing primitive a skeleton needs.
 *
 * Deliberately static -- no shimmer. A light sweeping across the blocks is a
 * continuous motion event competing for attention with whatever is actually
 * animating on screen (on the detail screen, the cover growing out of the tapped
 * card), and on a load that takes several seconds it becomes the thing the eye
 * settles on.
 */
@Composable
fun SkeletonBlock(
    width: Dp,
    height: Dp,
    color: Color,
    corner: Dp = 6.dp,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(corner))
            .background(color),
    )
}
