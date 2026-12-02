package com.example.nhentai.data.download

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Internal signal that the *set* of running downloads may have changed.
 *
 * # What this is not
 *
 * It carries no user-facing message. Download progress and outcomes are shown by
 * the downloads screen itself -- a card that turns into its finished state, a
 * badge, a ring -- and nothing is announced over the rest of the app.
 *
 * An earlier revision also emitted `Started` / `Completed` / `Failed` /
 * `Cancelled` as user notices and displayed them as banners. That was removed:
 * the banner host is shared with every other notice in the app, and a download
 * generating one message per stage meant a batch of downloads produced a queue of
 * them that could not be dismissed faster than they arrived. The feature was
 * costing far more than it was worth.
 *
 * The signal itself is still needed: `DownloadRepository.activeDownloads` polls
 * WorkManager, and this is what tells it *when* to poll instead of running a
 * timer. Without it that flow would either tick forever or never refresh.
 */
@Singleton
class DownloadEvents @Inject constructor() {

    private val _lifecycle = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Fires whenever a download started, finished, failed or was cancelled.
     *
     * `extraBufferCapacity` is what makes this safe to rely on: a download queued
     * while the downloads screen is not subscribed still wakes it, because the
     * signal waits in the buffer instead of being dropped by a flow with no
     * collectors.
     */
    val lifecycle: SharedFlow<Unit> = _lifecycle.asSharedFlow()

    /**
     * Non-suspending so it can be called from a worker, which has no scope to
     * spare and no reason to wait for a UI that may not exist.
     */
    fun emit() {
        _lifecycle.tryEmit(Unit)
    }
}
