package com.example.nhentai.ui.feature.reader

import android.content.Context
import android.net.ConnectivityManager
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import com.example.nhentai.data.preferences.ReaderPreferences
import com.example.nhentai.data.preferences.ReaderSettings
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withTimeoutOrNull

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
@OptIn(FlowPreview::class)
@Composable
fun PagePrefetcher(
    pages: List<ReaderPage>,
    currentIndex: Int,
    preferences: ReaderPreferences,
) {
    val context = LocalContext.current
    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = ReaderSettings())
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    // Prefetch only once scrolling has settled.
    //
    // `currentIndex` changes on every page the user crosses, and a fast drag
    // crosses many. Restarting the batch on each of them would cancel the batch
    // it just started -- and since the pages are only useful *before* the user
    // reaches them, a batch that is cancelled on the next page is a batch that
    // never helps. On a quick scroll the prefetch would be torn down faster than
    // it can run, which is both wasted traffic and no benefit.
    //
    // So the index is debounced: the batch restarts only after the reader has
    // stayed on one page for [PREFETCH_DEBOUNCE_MS]. `collectLatest` then cancels
    // whatever the previous stop had queued before starting the new batch, which
    // is what keeps the queue from growing during a long drag.
    //
    // This used to be a `produceState` keyed on `currentIndex`, which looked like
    // debouncing but was not: keying on the value meant it restarted on every
    // change and copied the new index straight through, so the effect below ran
    // once per page crossed.
    //
    // The index reaches the flow through `rememberUpdatedState`, not as the
    // parameter directly. `snapshotFlow` records the snapshot reads made inside
    // its lambda; reading a captured `Int` records nothing, because the parameter
    // is read at the call site (in the parent) rather than here. A flow over that
    // Int emitted its one initial value and then never again, so only the pages
    // ahead of wherever the reader opened were ever warmed. Reading the `State`
    // returned by `rememberUpdatedState` inside the lambda is a real snapshot
    // read, so every change to the index re-emits -- and the effect itself stays
    // keyed without the index, which is what keeps it from restarting.
    val index by rememberUpdatedState(currentIndex)
    LaunchedEffect(pages, settings, context, powerManager, connectivityManager) {
        if (pages.isEmpty() || settings.prefetchPageCount <= 0) return@LaunchedEffect

        val imageLoader = SingletonImageLoader.get(context)

        snapshotFlow { index }
            .debounce(PREFETCH_DEBOUNCE_MS)
            .collectLatest { settledIndex ->
                val effectivePrefetchCount = resolveEffectivePrefetchCount(
                    configuredCount = settings.prefetchPageCount,
                    powerManager = powerManager,
                    connectivityManager = connectivityManager,
                )
                if (effectivePrefetchCount <= 0) return@collectLatest

                // Only forward. Scrolling up is rarer, and prefetching both
                // directions doubles the wasted traffic when the user closes the
                // reader right away.
                val range = (settledIndex + 1)..(settledIndex + effectivePrefetchCount)

                android.util.Log.d(
                    "PagePrefetcher",
                    "prefetching ${range.first}..${range.last} (of ${pages.size})",
                )

                val inFlight = mutableListOf<Disposable>()
                try {
                    range.forEach { pageIndex ->
                        val page = pages.getOrNull(pageIndex) ?: return@forEach

                        // A downloaded page needs no warming: reading it from disk
                        // is already faster than any network fetch, and enqueueing
                        // it would only fill the cache with a copy of a file that
                        // is right there.
                        if (page.isLocal) return@forEach

                        inFlight += imageLoader.enqueue(
                            ImageRequest.Builder(context)
                                .data(page.source)
                                // Write through to disk, keep nothing in memory.
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .build(),
                        )
                    }
                    // Await actual completion (up to a generous ceiling matching the
                    // HTTP read timeout) instead of cutting off slow/proxied batches
                    // prematurely; scrolling or leaving cancels immediately via finally.
                    withTimeoutOrNull(PREFETCH_BATCH_TIMEOUT_MS) {
                        inFlight.forEach { it.job.join() }
                    }
                } finally {
                    inFlight.forEach(Disposable::dispose)
                }
            }
    }
}

private fun resolveEffectivePrefetchCount(
    configuredCount: Int,
    powerManager: PowerManager?,
    connectivityManager: ConnectivityManager?,
): Int {
    if (configuredCount <= 0) return 0
    if (powerManager?.isPowerSaveMode == true) return 0
    if (connectivityManager?.isActiveNetworkMetered == true) {
        return configuredCount.coerceAtMost(1)
    }
    return configuredCount
}

/** Upper bound for a single prefetch batch before stale requests are disposed. */
private const val PREFETCH_BATCH_TIMEOUT_MS = 30_000L

/**
 * How long the reader must stay on one page before the pages ahead are fetched.
 *
 * Short enough that a reader who lands on a page and pauses still gets the next
 * ones warmed before they scroll, long enough that a continuous drag does not
 * start and cancel a batch per page. Below about 100ms a fast scroll still
 * slips through; above about 300ms the prefetch starts arriving later than the
 * scroll it was meant to get ahead of.
 */
private const val PREFETCH_DEBOUNCE_MS = 150L
