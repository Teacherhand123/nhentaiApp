package com.example.nhentai.ui.navigation.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * The cover image on the detail screen, animated from the tapped card's bounds.
 *
 * When [SharedGalleryTransition.isActive] names this gallery, the cover starts
 * life at the card's rectangle (position *and* size) and grows into the final
 * cover box, while the corner radius eases from card-like to square. That is
 * what makes the image read as "the card opened up" rather than a new screen
 * appearing.
 *
 * The layout height is reserved up front via [heightFraction], so the content
 * below never reflows while the animation runs.
 */
@Composable
fun HeroCover(
    transition: SharedGalleryTransition,
    galleryId: Long,
    /**
     * Whatever Coil should load: a downloaded [java.io.File] when the gallery is
     * on disk, otherwise the cover URL.
     *
     * Typed as `Any` rather than `String` so a local file can be passed without
     * converting it to a `file://` URI, which Coil would then have to parse back.
     */
    imageSource: Any,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    heightFraction: Float = 0.75f,
    expandedCorner: Dp = 0.dp,
    collapsedCorner: Dp = 12.dp,
) {
    val isShared = transition.galleryId == galleryId && transition.originBounds != null

    // Latch the fact that this screen *was* opened as a shared element. The
    // transition state is cleared when the destination leaves, which would flip
    // `isShared` to false mid-exit and make the cover snap between geometries.
    // Remembering it keeps the cover pinned at its final size for the whole
    // lifetime of the screen.
    val startedShared = remember { isShared }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
    ) {
        val containerWidth = constraints.maxWidth.toFloat()
        val finalHeight = containerWidth * heightFraction
        val finalRect = remember(containerWidth, finalHeight) {
            Rect(offset = Offset.Zero, size = Size(containerWidth, finalHeight))
        }

        // Starts collapsed so the first frame already sits on the tapped card.
        val progress = remember { Animatable(if (startedShared) 0f else 1f) }

        // Grow only. This must never animate or snap *back*: the moment the value
        // drops, the largest element on screen changes size, which is exactly the
        // "scales then vanishes" artefact we are trying to remove. Returning is a
        // plain fade at the page level, so the cover simply holds its final
        // geometry and fades out with everything else.
        LaunchedEffect(startedShared) {
            if (startedShared && progress.value == 0f) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(SharedMotion.EXPAND, easing = FastOutSlowInEasing),
                )
            }
        }

        // Once expanded the origin is irrelevant; falling back to finalRect keeps
        // the geometry stable even after the holder is cleared on exit.
        val origin = transition.originBounds ?: finalRect
        val current = if (progress.value >= 1f) finalRect else lerpRect(origin, finalRect, progress.value)
        val corner = lerpDp(collapsedCorner, expandedCorner, progress.value)
        val density = LocalDensity.current

        // Reserve the final height so nothing below jumps while animating.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .size(
                    width = with(density) { containerWidth.toDp() },
                    height = with(density) { finalHeight.toDp() },
                ),
        ) {
            Box(
                modifier = Modifier
                    .offset(
                        x = with(density) { current.left.toDp() },
                        y = with(density) { current.top.toDp() },
                    )
                    .size(
                        width = with(density) { current.width.toDp() },
                        height = with(density) { current.height.toDp() },
                    )
                    .clip(RoundedCornerShape(corner))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .semantics { this.contentDescription = contentDescription.orEmpty() },
            ) {
                AsyncImage(
                    model = imageSource,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

// region geometry helpers

internal fun lerpRect(from: Rect, to: Rect, fraction: Float): Rect = Rect(
    left = from.left + (to.left - from.left) * fraction,
    top = from.top + (to.top - from.top) * fraction,
    right = from.right + (to.right - from.right) * fraction,
    bottom = from.bottom + (to.bottom - from.bottom) * fraction,
)

internal fun lerpDp(from: Dp, to: Dp, fraction: Float): Dp =
    Dp(from.value + (to.value - from.value) * fraction)

// endregion
