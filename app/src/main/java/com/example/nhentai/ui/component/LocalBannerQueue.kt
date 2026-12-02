package com.example.nhentai.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

/**
 * The app-wide banner queue, reachable from any screen.
 *
 * # Why a composition local rather than a parameter
 *
 * The queue has to be a single instance for the whole app -- that is the point of
 * it -- but the screens that emit into it are six levels apart in the navigation
 * graph and share no direct parent other than the root. Threading it through as a
 * parameter would mean every route, every section frame and every scaffold
 * carrying a value none of them uses themselves.
 *
 * # Why it is not defaulted
 *
 * There is no sensible fallback. A screen that emits into a private queue would
 * have its message shown by a host that does not exist, and would fail silently --
 * which is exactly the class of bug this refactor is meant to remove. An error
 * at composition time is better than a notice nobody sees.
 *
 * Set once, in [com.example.nhentai.ui.NhentaiApp], above the navigation graph.
 */
val LocalBannerQueue = compositionLocalOf<BannerQueueState> {
    error(
        "No BannerQueueState provided. Signals must be emitted through the queue " +
            "installed by NhentaiApp, not a queue owned by the screen.",
    )
}

/** Reads the shared queue. Convenience over [LocalBannerQueue].current. */
@Composable
fun rememberBannerQueue(): BannerQueueState = LocalBannerQueue.current
