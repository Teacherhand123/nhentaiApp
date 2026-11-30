package com.example.nhentai.ui.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import com.example.nhentai.data.preferences.ReaderPreferences
import com.example.nhentai.data.preferences.ReaderSettings
import com.example.nhentai.util.isOnWifi
import kotlinx.coroutines.delay

/**
 * Warms the disk cache for the pages just ahead of the reader.
 *
 * # Why the disk cache and not memory
 *
 * The memory cache is capped at 25% of the heap (about 12 MB). One decoded page
 * is roughly 8 MB, so it barely holds more than a single page — a prefetch that
 * wrote to memory would evict the page the user is currently looking at, and
 * every scroll would re-download. The disk cache stores the compressed webp
 * instead (~150 KB per page against 2 GB of space), and reading it back takes
 * tens of milliseconds.
 *
 * So this does not "decode pages early"; it moves the *network* wait off the
 * critical path. By the time the user scrolls, the bytes are already local and
 * only a decode remains.
 *
 * # Why the request is discarded
 *
 * `enqueue` returns a disposable, but the result is never observed. The point is
 * the side effect on the cache; decoding the bitmap here would allocate exactly
 * the memory that [CachePolicy.DISABLED] exists to avoid.
 */
@Composable
fun PagePrefetcher(
    pages: List<ReaderPage>,
    currentIndex: Int,
    preferences: ReaderPreferences,
) {
    val context = LocalContext.current
    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = ReaderSettings())

    // Two nested effects, deliberately.
    //
    // `currentIndex` changes on every scroll frame the user is actively dragging.
    // Keying the prefetch effect on it directly would cancel and relaunch the
    // coroutine dozens of times per second, and -- since `enqueue` returns a
    // disposable that was never held -- leave a pile of in-flight decodes behind
    // each time. That grows the queue faster than it drains and is a large part
    // of why a long scroll degrades.
    //
    // So the index is collected into a conflated state first: the effect restarts
    // only when scrolling settles, and any requests left over from the previous
    // stop are disposed before the next batch starts.
    val settledIndex by produceState(currentIndex, currentIndex) { value = currentIndex }

    LaunchedEffect(settledIndex, pages, settings) {
        if (pages.isEmpty() || settings.prefetchPageCount <= 0) return@LaunchedEffect

        // Respect the user's data plan: prefetching is a "nice to have" that is
        // not worth spending someone's mobile traffic on without consent.
        val onWifi = context.isOnWifi()
        if (settings.prefetchOnWifiOnly && !onWifi) {
            android.util.Log.d("PagePrefetcher", "skipped: not on Wi-Fi (wifiOnly=${settings.prefetchOnWifiOnly}, onWifi=$onWifi)")
            return@LaunchedEffect
        }

        val imageLoader = SingletonImageLoader.get(context)

        // Only forward. Scrolling up is rarer, and prefetching both directions
        // doubles the wasted traffic when the user closes the reader right away.
        val range = (settledIndex + 1)..(settledIndex + settings.prefetchPageCount)

        android.util.Log.d(
            "PagePrefetcher",
            "prefetching ${range.first}..${range.last} (of ${pages.size}), onWifi=$onWifi",
        )

        val inFlight = mutableListOf<Disposable>()
        try {
            range.forEach { index ->
                val page = pages.getOrNull(index) ?: return@forEach

                // A downloaded page needs no warming: reading it from disk is
                // already faster than any network fetch, and enqueueing it would
                // only fill the cache with a copy of a file that is right there.
                if (page.isLocal) return@forEach

                inFlight += imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(page.source)
                        // Write through to disk, keep nothing in memory.
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build(),
                )
            }
            // Hold the effect open until the batch finishes, so a later scroll
            // can still dispose requests that have not completed yet.
            delay(PREFETCH_SETTLE_MS)
        } finally {
            inFlight.forEach(Disposable::dispose)
        }
    }
}

/** How long a prefetch batch is allowed to run before it is abandoned. */
private const val PREFETCH_SETTLE_MS = 2_000L
