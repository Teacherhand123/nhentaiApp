package com.example.nhentai.ui.navigation.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/**
 * Geometry hand-off between a tapped grid card and the detail cover.
 *
 * Compose's `SharedTransitionLayout` only matches elements within one layout
 * scope, and Navigation Compose 2.10 exposes no cross-destination support (its
 * artifact contains no shared-transition API). The hand-off is therefore done
 * explicitly: the list records the card's bounds on tap, the detail screen reads
 * them and animates its cover from there, and popping reverses it.
 *
 * State lives outside both destinations so it survives the swap.
 */
@Stable
class SharedGalleryTransition {

    /** Gallery whose cover is currently mid-flight, or null when idle. */
    var galleryId by mutableStateOf<Long?>(null)
        private set

    /** Bounds of the tapped card in root coordinates. */
    var originBounds by mutableStateOf<Rect?>(null)
        private set

    /** True once the user has initiated a pop, so the detail knows to shrink back. */
    var returning by mutableStateOf(false)
        private set

    private var progress = Animatable(0f)

    /** 0f = card geometry, 1f = final cover geometry. */
    val fraction: Float get() = progress.value

    val isActive: Boolean get() = galleryId != null

    /** Records the tapped card's bounds; the animation starts from 0. */
    fun begin(id: Long, bounds: Rect) {
        galleryId = id
        originBounds = bounds
        returning = false
        progress = Animatable(0f)
    }

    /** Call from the detail screen once it has laid out. */
    suspend fun expand(durationMillis: Int = SharedMotion.EXPAND) {
        progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing))
    }

    /** Call when the detail screen starts popping. */
    suspend fun collapse(durationMillis: Int = SharedMotion.COLLAPSE) {
        returning = true
        progress.animateTo(0f, tween(durationMillis, easing = FastOutSlowInEasing))
    }

    /** Releases the hand-off so the next tap starts from scratch. */
    fun clear() {
        galleryId = null
        originBounds = null
        returning = false
    }
}

/** Shared timing so the hero and the surrounding fade stay in sync. */
object SharedMotion {
    const val EXPAND = 320
    const val COLLAPSE = 260

    /** Page-level fade that accompanies the shared element. */
    const val CONTENT_FADE = 220
}

/**
 * Process-wide holder.
 *
 * A plain singleton rather than a Hilt binding on purpose: this is transient
 * view state, and injecting it would invite feature code to depend on it.
 */
object SharedGalleryTransitionHolder {
    val instance: SharedGalleryTransition by lazy { SharedGalleryTransition() }
}

@Composable
fun rememberSharedGalleryTransition(): SharedGalleryTransition =
    remember { SharedGalleryTransitionHolder.instance }
