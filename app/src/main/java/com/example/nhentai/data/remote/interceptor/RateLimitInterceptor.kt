package com.example.nhentai.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Client-side throttling, one budget per endpoint.
 *
 * The nhentai API meters each route separately and the numbers are small enough
 * that a normal screen can exhaust one of them without noticing: `/search` is
 * 10/min and `/galleries/popular` is 8/min, anonymously. Firing requests as fast
 * as the user taps therefore breaks the app on its own first launch, and the
 * only feedback is a `429` that arrives after the fact.
 *
 * So requests are paced here, before they leave. Each route keeps a sliding
 * window of recent call timestamps; when the window is full the call waits for
 * the oldest one to age out. That is strictly better than reacting to `429`s:
 * the user never sees a rate-limit error for traffic the app knew was coming.
 *
 * ## Why blocking is acceptable
 *
 * OkHttp runs interceptors on its own dispatcher thread, never the main thread,
 * so waiting here stalls one background thread rather than the UI. Calls are
 * still executed concurrently -- the lock is held only to update the window,
 * not during the wait.
 *
 * The wait is deliberately capped at [MAX_WAIT_MILLIS]. A user staring at a
 * spinner for a minute is worse than an error, and the retry interceptor will
 * pick the request up again shortly.
 */
internal class RateLimitInterceptor(
    /** Whether requests carry credentials, which roughly doubles the budgets. */
    private val isAuthenticated: () -> Boolean,
    /** Invoked when a call has to wait, for logging/metrics. */
    private val onThrottled: (path: String, waitedMillis: Long) -> Unit = { _, _ -> },
    /** Invoked on every completed response, for surfacing state to the UI. */
    private val onObserved: (RateLimitSnapshot) -> Unit = {},
) : Interceptor {

    /** Per-route sliding windows. Keyed by the normalised path. */
    private val windows = ConcurrentHashMap<String, SlidingWindow>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = RateLimitRegistry.normalize(request.url.encodedPath)
        val rule = RateLimitRegistry.ruleFor(path, isAuthenticated())

        // The callback is invoked *before* waiting, not after: a caller watching
        // for throttle events (a spinner, a log, a test) needs to know the wait
        // is happening while it happens, not once it is over.
        val waited = awaitSlot(path, rule, onWaitStart = { millis ->
            onThrottled(path, millis)
        })
        check(waited >= 0)

        val response = chain.proceed(request)
        response.toSnapshotOrNull()?.let(onObserved)
        return response
    }

    /**
     * Reserves a slot in [path]'s window, blocking if the budget is spent.
     *
     * @return how long the caller had to wait, in milliseconds.
     */
    /**
     * Reserves a slot, waiting if the budget is spent.
     *
     * [MAX_WAIT_MILLIS] bounds the *total* time spent waiting, not each sleep. A
     * route whose window is a full minute can need several successive waits to
     * see a slot free up, and recursing without a shared ceiling would let one
     * request block for the whole window.
     *
     * @return how long the caller waited, in milliseconds.
     */
    private fun awaitSlot(
        path: String,
        rule: RateLimitRule,
        onWaitStart: (Long) -> Unit,
    ): Long {
        val window = windows.getOrPut(path) { SlidingWindow(rule) }
        window.updateRule(rule)

        var waitedTotal = 0L
        var notified = false

        while (true) {
            val waitMillis = window.reserve()
            if (waitMillis <= 0L) return waitedTotal

            // Told before sleeping, so observers see the throttle as it starts.
            if (!notified) {
                onWaitStart(waitMillis)
                notified = true
            }

            val remainingBudget = MAX_WAIT_MILLIS - waitedTotal
            if (remainingBudget <= 0L) {
                // Waited long enough. The request goes out anyway: the retry
                // interceptor handles the 429 if the server disagrees.
                return waitedTotal
            }

            val slice = waitMillis.coerceAtMost(remainingBudget)
            Thread.sleep(slice)
            waitedTotal += slice
        }
    }

    private companion object {
        /**
         * The longest this interceptor will hold a request back. Beyond this the
         * request goes out anyway and the retry interceptor deals with the `429`
         * if one comes back.
         */
        const val MAX_WAIT_MILLIS = 8_000L
    }
}

/**
 * A sliding window of request timestamps for one route.
 *
 * Timestamps older than the window are pruned lazily on every access, which
 * keeps memory bounded at `permits` entries per route without a background
 * sweeper.
 */
private class SlidingWindow(rule: RateLimitRule) {

    private val lock = Any()

    @Volatile
    private var rule: RateLimitRule = rule

    /** Ascending order; oldest first. */
    private val timestamps = ArrayDeque<Long>(rule.permits)

    fun updateRule(newRule: RateLimitRule) {
        rule = newRule
    }

    /**
     * Records a request if the budget allows, otherwise reports how long to wait.
     *
     * @return 0 when the slot was taken, otherwise the milliseconds until a slot
     *   frees up.
     */
    fun reserve(): Long = synchronized(lock) {
        val now = System.nanoTime()
        val windowNanos = TimeUnit.MILLISECONDS.toNanos(rule.windowMillis)

        // Drop everything that has aged out of the window.
        while (timestamps.isNotEmpty() && now - timestamps.first() >= windowNanos) {
            timestamps.removeFirst()
        }

        if (timestamps.size < rule.permits) {
            timestamps.addLast(now)
            return 0L
        }

        // Full: the oldest entry has to leave before another can enter.
        val oldest = timestamps.first()
        val freeAt = oldest + windowNanos
        val waitMillis = TimeUnit.NANOSECONDS.toMillis(freeAt - now) + 1
        return waitMillis.coerceAtLeast(1L)
    }
}

/**
 * Rate-limit state parsed from a single response, kept for the UI layer.
 *
 * The server also reports its own view of the budget through headers. When they
 * are present they win over the local guess, because only the server knows about
 * traffic from other devices or a different build on the same IP.
 */
data class RateLimitSnapshot(
    val requestPath: String,
    /** Requests still allowed in the current window, when the server reports it. */
    val remaining: Int?,
    /** Unix seconds at which the current window resets, when reported. */
    val resetAtEpochSeconds: Long?,
    /** Seconds to wait, present on `429` responses. */
    val retryAfterSeconds: Long?,
    val isLimited: Boolean,
)

private fun Response.toSnapshotOrNull(): RateLimitSnapshot? {
    val remaining = header("X-RateLimit-Remaining")?.toIntOrNull()
    val reset = header("X-RateLimit-Reset")?.toLongOrNull()
    val retryAfter = header("Retry-After")?.toLongOrNull()

    if (remaining == null && reset == null && retryAfter == null && code != 429) return null

    return RateLimitSnapshot(
        requestPath = RateLimitRegistry.normalize(request.url.encodedPath),
        remaining = remaining,
        resetAtEpochSeconds = reset,
        retryAfterSeconds = retryAfter,
        isLimited = code == 429,
    )
}
