package com.example.nhentai.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

/**
 * Tracks how visible the app chrome (bottom bar) should be, driven by scroll.
 *
 * Scrolling down hides the chrome so the artwork gets the whole screen; scrolling
 * up brings it back. The value is a plain `0f..1f` fraction rather than a boolean
 * so the bar can fade and slide continuously instead of popping.
 *
 * Deliberately *not* driven by `LazyGridState` observers: the grid is inside a
 * paging source and its state is not reachable from the scaffold. The screen
 * reports scroll deltas instead, which keeps this class independent of any
 * particular list implementation.
 */
@Stable
class ChromeVisibility {

    /** 1f = fully shown, 0f = fully hidden. */
    var fraction by mutableFloatStateOf(1f)
        private set

    private var accumulated = 0f

    /** Set once composition starts; without it [onScroll] cannot animate. */
    private var scope: CoroutineScope? = null

    private var animation: Job? = null

    /**
     * Feeds a scroll delta in pixels.
     *
     * A small accumulator prevents jitter: tiny scrolls (a few px) are ignored,
     * so the bar does not flicker while the user rests a finger on the screen.
     */
    fun onScroll(deltaPx: Float) {
        if (deltaPx == 0f) return

        // Directly mapped to the scroll distance, not gated behind a threshold.
        //
        // The previous accumulator waited for ~48 px of travel before moving at
        // all, so the response felt detached from the gesture. Here the chrome
        // tracks the finger: scrolling down reduces `fraction` in proportion to
        // how far the list moved, and scrolling up restores it. The list still
        // drives the value, but the motion is continuous.
        val delta = deltaPx / TRAVEL_PX
        val next = (fraction - delta).coerceIn(0f, 1f)
        if (next == fraction) return

        animation?.cancel()
        fraction = next
    }

    /**
     * Drives [fraction] toward [target] over [SCROLL_ANIMATION_MS].
     *
     * Previously this assigned the value directly, so the bar and the tab row
     * vanished in a single frame — that is what read as "the tab just disappears"
     * rather than sliding away. Animating here means every consumer of [fraction]
     * (bottom bar height, tab offset, pager position) moves together and smoothly
     * without each one needing its own animation.
     */
    private fun animateTo(target: Float) {
        if (fraction == target && animation?.isActive != true) return

        animation?.cancel()

        val currentScope = scope
        if (currentScope == null) {
            // Called before composition attached a scope; snap so the state is at
            // least consistent.
            fraction = target
            return
        }

        animation = currentScope.launch {
            animate(
                initialValue = fraction,
                targetValue = target,
                animationSpec = tween(SCROLL_ANIMATION_MS, easing = FastOutSlowInEasing),
            ) { value, _ -> fraction = value }
        }
    }

    /** Attaches a coroutine scope so [onScroll] can animate. */
    fun attachScope(scope: CoroutineScope) {
        this.scope = scope
    }

    fun hide() {
        accumulated = 0f
        animateTo(0f)
    }

    fun show() {
        accumulated = 0f
        animateTo(1f)
    }

    private companion object {
        /**
         * Scroll distance, in pixels, that fully hides or reveals the chrome.
         *
         * ~180 px is about one thumbnail row, so a deliberate flick moves the
         * controls out of the way while a small nudge barely shifts them.
         */
        const val TRAVEL_PX = 180f

        /**
         * How long the chrome takes to slide away or come back.
         *
         * 200 ms was short enough that the transition read as an instant
         * disappearance — the eye never saw the movement, only the result. 280 ms
         * is still snappy but long enough to register as motion.
         */
        const val SCROLL_ANIMATION_MS = 280
    }
}

@Composable
fun rememberChromeVisibility(): ChromeVisibility = remember { ChromeVisibility() }

/** Height the bottom bar occupies when fully shown. */
val BottomBarHeight = 80.dp
