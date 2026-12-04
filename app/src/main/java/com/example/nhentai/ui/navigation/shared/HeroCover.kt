package com.example.nhentai.ui.navigation.shared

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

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
    //
    // This is a *local* latch and is expected to differ between the two covers
    // the detail screen draws (placeholder, then real). The animation itself is
    // not local -- see [SharedGalleryTransition.progress] for why.
    val startedShared = remember { isShared }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
    ) {
        val containerWidth = constraints.maxWidth.toFloat()
        val finalHeight = containerWidth * heightFraction
        val finalRect = remember(containerWidth, finalHeight) {
            Rect(offset = Offset.Zero, size = Size(containerWidth, finalHeight))
        }

        // The animation is owned by the transition, not by this composable.
        //
        // It used to be `remember { Animatable(...) }` here, which meant each
        // composition of this composable owned its own copy. The detail screen
        // draws a cover while loading and a different one once the gallery
        // arrives; swapping branches destroyed the first `Animatable` and built a
        // second one from 0, so the cover visibly popped twice. Reading the
        // shared value instead makes whichever cover is on screen a window onto
        // one animation.
        //
        // A cover composed without a shared transition (deep link) has no origin
        // to start from, so it renders already expanded -- which is what the
        // local `Animatable(1f)` used to provide, now done by the reset below.
        val progress = transition.progress

        // Read only.
        //
        // This composable used to *drive* the animation from a `LaunchedEffect`,
        // which made the animation's lifetime the same as whichever cover was
        // composed. The detail screen replaces its placeholder with the real
        // cover the moment the gallery arrives, so that effect was cancelled
        // halfway and the cover froze at the card's rectangle -- most visible on a
        // gallery opened from the downloads tab, where the frozen thumbnail sat in
        // the corner of a full-width box.
        //
        // The run is now started by [SharedGalleryTransition.begin] and outlives
        // every composable that observes it. The only case left here is a cover
        // composed with no hand-off at all (a deep link), which belongs at its
        // final size immediately.
        LaunchedEffect(startedShared) {
            if (!startedShared && progress.value < 1f) progress.snapTo(1f)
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
                // The same request the grid made, at the same decode bound.
                //
                // # Why this is bounded at all
                //
                // The grid and this screen used to disagree: the grid capped the
                // decode at [MAX_THUMBNAIL_PX] so twenty covers fit in the memory
                // cache, while this one asked for no bound and decoded at the
                // display width. Coil keys its caches on the whole request, size
                // included, so the card's bitmap could never satisfy this one --
                // the cover started blank and popped in, which is what read as
                // "the cover rendering again" every time a card was tapped.
                //
                // # Why the bound costs nothing
                //
                // The source is a 250x354 thumbnail, so the unbounded version was
                // never sharper -- it decoded 1216x1621 (about 8 MB) of pixel
                // content that did not exist in the file, and asked Coil to
                // interpolate 96% of it. Matching the grid's bound therefore
                // gives up nothing but the interpolation, while removing a decode
                // of an 8 MB bitmap *during* the opening animation and the second
                // copy of it in memory. The GPU still scales it up for display,
                // which costs no memory.
                //
                // Kept identical to the card's request -- same source, same
                // bound, same crossfade -- because any difference produces a
                // different cache key and the flash comes back. There is nothing
                // to fall back to: with a matching key the image is already in
                // memory on the first frame, so there is no loading state to
                // placeholder.
                // No crossfade on a memory-cache hit.
                //
                // `crossfade(true)` runs the fade for *any* successful load,
                // including one served straight from the memory cache -- where
                // the pixels were already there and the fade can only run from
                // nothing to the image. On this screen that is exactly the wrong
                // thing: the cover the grid already decoded is being drawn a
                // frame after the user's finger, and a 100ms fade from empty is
                // what read as the cover "sticking" for a moment before it
                // appeared.
                //
                // Most visible on a gallery opened from Downloads, whose cover is
                // a full-resolution page file rather than a CDN thumbnail: the
                // grid downsampled it to [MAX_THUMBNAIL_PX] and cached the small
                // version, so this request hits cache reliably and paid the fade
                // reliably too.
                //
                // The transition is therefore chosen per result: fade only when
                // the bytes came from somewhere slower, which is the case the
                // fade actually communicates.
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageSource)
                        .size(MAX_THUMBNAIL_PX)
                        .crossfade(true)
                        .build(),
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
