package com.example.nhentai.data.download

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Paces requests to a fixed rate.
 *
 * # Why a rate limit on top of a concurrency limit
 *
 * A concurrency limit bounds how many requests are in flight, not how fast they
 * are issued. With three slots and a fast connection the client can still push
 * ten requests a second -- the same burst a scraper produces, which is what the
 * CDN reacts to. This bounds the *rate* instead, so the request pattern stays the
 * same whether the network is fast or slow.
 *
 * # How it works
 *
 * Each caller claims the next free instant and waits for it. There is no queue
 * object: the wait is implicit in `nextFreeAt`, which advances by one interval per
 * claim. Callers therefore leave in the order they arrived, spaced evenly.
 *
 * The first claim is free -- `nextFreeAt` starts at zero -- so a single page
 * download does not pay an artificial delay.
 */
class TokenBucket(
    /** Requests permitted per second, averaged over time. */
    private val permitsPerSecond: Int,
) {

    private val mutex = Mutex()

    /**
     * The next instant a request may be issued, on [System.nanoTime]'s clock.
     *
     * Guarded by [mutex]. A plain `Long` rather than an `AtomicLong` because the
     * read-modify-write has to be atomic as a whole, not field by field.
     */
    private var nextFreeAtNanos: Long = 0L

    /** Waits until this caller's turn, then returns. */
    suspend fun acquire() {
        val waitMillis = mutex.withLock {
            val now = System.nanoTime()
            // Never schedule into the past: if the bucket has been idle, the next
            // request goes immediately rather than banking unused permits.
            val slot = maxOf(now, nextFreeAtNanos)
            nextFreeAtNanos = slot + NANOS_PER_SECOND / permitsPerSecond
            (slot - now) / NANOS_PER_MILLI
        }

        if (waitMillis > 0) delay(waitMillis)
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000L
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
