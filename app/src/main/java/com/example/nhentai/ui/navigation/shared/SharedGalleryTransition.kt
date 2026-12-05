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
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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

    /**
     * Bounds of the expanded cover on the detail screen in root coordinates.
     *
     * Recorded while the detail screen is settled so a return animation starts
     * from where the cover actually sits (including any scroll offset) rather
     * than assuming `(0, 0)`.
     */
    var targetBounds by mutableStateOf<Rect?>(null)
        private set

    /**
     * Root bounds of the floating [com.example.nhentai.ui.component.PageBar] pill,
     * so the return overlay stays behind it rather than flashing over it when a
     * card sits underneath the bar.
     */
    var pageBarBounds by mutableStateOf<Rect?>(null)
        private set

    /**
     * The cover the tapped card was showing, or null when it had none.
     *
     * Carried so the detail screen can draw the cover *while its data is still
     * loading*: the bitmap is already decoded and in the memory cache from the
     * grid, so this costs nothing to display and the shared-element animation has
     * something real to grow rather than a spinner.
     *
     * A URL rather than the loaded image itself -- what the card held is a Coil
     * request, not a bitmap, and re-issuing the same request is how the cache gets
     * hit. See `HeroCover` for why the decode bound has to match the card's too.
     */
    var coverSource by mutableStateOf<Any?>(null)
        private set

    /**
     * Title the tapped card was showing, or null when it had none.
     *
     * Same reasoning as [coverSource]: the card already knows what this gallery is
     * called, so the detail screen can put its name on screen during the request
     * instead of showing a nameless cover. A loading screen with a title reads as
     * "this gallery, still arriving"; the same screen without one reads as a
     * generic placeholder, and on a slow connection that difference is the whole
     * perceived speed of the transition.
     *
     * [japaneseTitle] travels beside it rather than being folded in, because which
     * of the two to draw depends on the detail screen's own language toggle -- a
     * choice this holder has no business making. The detail screen picks, the same
     * way it picks once its data arrives.
     *
     * Only ever a display string. Nothing here is a fact the screen may build on:
     * the downloads tab synthesises its [Gallery] from metadata, so fields beyond
     * the title are placeholders there (see `DownloadEntry.asGallery`).
     */
    var title by mutableStateOf<String?>(null)
        private set

    /** Alternate title, when the tapped card's gallery had one. */
    var japaneseTitle by mutableStateOf<String?>(null)
        private set

    /** True once the user has initiated a pop, so the detail knows to shrink back. */
    var returning by mutableStateOf(false)
        private set

    /**
     * The one animation driving every cover drawn for this gallery.
     *
     * # Why this is not local to the composable
     *
     * It used to be, and that broke in a way that is easy to reproduce and hard
     * to guess: the detail screen draws its cover from **two** places -- a
     * placeholder while the gallery is loading, and the real one once it arrives
     * -- and a `remember { Animatable() }` inside the composable belongs to that
     * composable instance. Swapping between the two branches destroys one and
     * builds the other, so the incoming cover started a *fresh* animation from 0
     * and the cover appeared to pop twice.
     *
     * Holding it here means both instances read the same value, and whichever one
     * is on screen is merely a window onto an animation that is already running
     * (or finished).
     *
     * Public rather than exposed as a `Float` for the same reason `Animatable` is
     * preferred over a `mutableStateOf(Float)` anywhere else: the reader needs to
     * read it in a lambda without subscribing the composition.
     */
    var progress = Animatable(0f)
        private set

    /**
     * Runs the expand animation independently of any composition.
     *
     * # Why the animation cannot live in the composable
     *
     * It used to be started from a `LaunchedEffect` inside `HeroCover`, and that
     * tied the animation's lifetime to whichever composable happened to be on
     * screen. The detail screen swaps its cover out the instant the gallery
     * arrives, so that effect was cancelled mid-flight -- leaving `progress`
     * stranded wherever the cancellation landed (at zero, if it had not started
     * yet) with nobody left to finish it. The cover then stayed pinned at the
     * card's rectangle, which is exactly what a download opened from the grid
     * looked like: a full-screen 4:3 box showing a thumbnail in its corner.
     *
     * Started here instead, from [begin], so the animation outlives the
     * placeholder that spawned it. `SupervisorJob` so one cancelled run cannot
     * poison the scope for the next tap.
     *
     * # Why `AndroidUiDispatcher` and not `Dispatchers.Main`
     *
     * `Animatable.animateTo` advances on animation frames, which it gets from a
     * `MonotonicFrameClock` in the coroutine context. `Dispatchers.Main` carries
     * no such clock -- the first version of this used it and the app crashed on
     * every tap with "A MonotonicFrameClock is not available in this
     * CoroutineContext". `AndroidUiDispatcher.Main` is the Compose-aware main
     * dispatcher and supplies one, which is also what a `LaunchedEffect` scope
     * has; moving the animation off the composable therefore means taking that
     * dispatcher with it.
     */
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)

    /**
     * The expand currently running, if any.
     *
     * Cancelled and replaced on each [begin], so a rapid second tap cannot have
     * two animations writing to `progress` at once.
     */
    private var expansion: Job? = null
    private var collapseJob: Job? = null

    /** 0f = card geometry, 1f = final cover geometry. */
    val fraction: Float get() = progress.value

    val isActive: Boolean get() = galleryId != null

    /** Records the detail cover's current root bounds for the return trip. */
    fun updateTargetBounds(bounds: Rect) {
        targetBounds = bounds
    }

    /** Records the floating page bar's pill bounds in root coordinates. */
    fun updatePageBarBounds(bounds: Rect) {
        pageBarBounds = bounds
    }

    /**
     * Records the tapped card's bounds; the animation starts from 0.
     *
     * @param cover whatever the card drew -- a URL string, or a downloaded
     *   [java.io.File]. Null when the card had no cover to show.
     * @param title the title that card displayed, so the detail screen can name the
     *   gallery while its own request is in flight. Null when the card had none.
     * @param japaneseTitle that gallery's alternate title, carried rather than
     *   chosen between -- see the field.
     */
    fun begin(
        id: Long,
        bounds: Rect,
        cover: Any? = null,
        title: String? = null,
        japaneseTitle: String? = null,
    ) {
        collapseJob?.cancel()
        galleryId = id
        originBounds = bounds
        targetBounds = null
        coverSource = cover
        this.title = title
        this.japaneseTitle = japaneseTitle
        returning = false
        progress = Animatable(0f)

        // Started here rather than from the composable, so that replacing the
        // placeholder with the real cover cannot cancel it. See [scope].
        expansion?.cancel()
        expansion = scope.launch {
            progress.animateTo(1f, tween(SharedMotion.EXPAND, easing = FastOutSlowInEasing))
        }
    }

    /**
     * Runs the cover from the card's geometry to its final box.
     *
     * Idempotent, and that is load-bearing: the detail screen calls this from
     * whichever cover is composed, and with two of them the second call would
     * otherwise restart an animation that is already halfway done -- the same
     * double pop this field was hoisted out of the composable to fix. Returning
     * early on anything already at or past 1 leaves the first run in charge.
     */
    fun expand(durationMillis: Int = SharedMotion.EXPAND) {
        // Nothing to do when [begin] already started the run, which is the normal
        // path. Kept for callers that open a cover without a tap behind it.
        if (progress.value >= 1f || expansion?.isActive == true) return

        expansion?.cancel()
        expansion = scope.launch {
            progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing))
        }
    }

    /**
     * Starts shrinking the cover back to [originBounds] on the root overlay.
     *
     * Non-blocking so a synchronous back handler can trigger the collapse and
     * immediately pop the back stack; [clear] runs once the shrink completes,
     * unless superseded by another [begin].
     */
    fun startCollapse(durationMillis: Int = SharedMotion.COLLAPSE) {
        val collapsingId = galleryId ?: return
        if (originBounds == null) return

        expansion?.cancel()
        collapseJob?.cancel()
        returning = true

        collapseJob = scope.launch {
            progress.animateTo(0f, tween(durationMillis, easing = FastOutSlowInEasing))
            if (galleryId == collapsingId && returning) {
                clear()
            }
        }
    }

    /** Call when the detail screen starts popping. */
    suspend fun collapse(durationMillis: Int = SharedMotion.COLLAPSE) {
        returning = true
        progress.animateTo(0f, tween(durationMillis, easing = FastOutSlowInEasing))
    }

    /**
     * Releases the hand-off so the next tap starts from scratch.
     *
     * [coverSource], [title] and [japaneseTitle] are deliberately left in place.
     * The detail screen reads them while it is being disposed -- its loading
     * placeholder is torn down after `onDispose` runs -- so clearing them here
     * would blank the cover and the title for the last frames of the exit. The
     * next `begin` overwrites them regardless.
     *
     * What does get cleared is everything a caller tests to decide whether the
     * hand-off applies at all: [galleryId] and [originBounds]. Leaving those set
     * would let a screen opened *without* a tap inherit the previous gallery's
     * geometry and title.
     */
    fun clear() {
        galleryId = null
        originBounds = null
        targetBounds = null
        returning = false
    }
}

/** Shared timing so the hero and the surrounding fade stay in sync. */
object SharedMotion {
    const val EXPAND = 320
    const val COLLAPSE = 280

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
