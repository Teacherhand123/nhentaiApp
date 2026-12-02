package com.example.nhentai.data.download

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Announcements about downloads, for the UI to react to anywhere.
 *
 * # Why this exists at all
 *
 * A download outlives the screen that started it. The user taps download on a
 * detail page, goes back to the feed, and twenty minutes later the gallery
 * finishes -- or gives up. Nothing on screen at that moment knows about it, and
 * the downloads screen is not where they are. Without a channel like this the only
 * feedback is a card quietly appearing in a tab the user is not looking at.
 *
 * It is also the only way to report *failure*: a worker returning
 * `Result.failure()` is completely silent, so a download that gave up looks
 * exactly like one that is still going.
 *
 * # Why a shared flow with no replay
 *
 * These are one-shot announcements. Replaying "downloaded" when the user rotates
 * the screen would say it twice for one event, and a stale "download failed" from
 * ten minutes ago is worse than saying nothing.
 *
 * The buffer holds several events rather than one: finishing two downloads in the
 * same second should produce two notices, not the last one only.
 */
@Singleton
class DownloadEvents @Inject constructor() {

    private val _events = MutableSharedFlow<DownloadEvent>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    private val _lifecycle = MutableSharedFlow<DownloadEvent>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Fires whenever the *set* of running downloads may have changed.
     *
     * Separate from [events] because the two have opposite audiences. [events]
     * exists to tell the user something; this one exists to tell the progress
     * poller when it is worth looking again, and the poller only cares whether a
     * download started or stopped -- not how far it has got.
     *
     * `extraBufferCapacity` is what makes this safe to rely on: a download queued
     * while the downloads screen is not subscribed still wakes it, because the
     * signal waits in the buffer instead of being dropped by a flow with no
     * collectors.
     *
     * `Started` is included even though the worker has not run yet. The screen has
     * to draw a card for a download that is queued and waiting on a network
     * constraint, and WorkManager will not report it as running until it is.
     */
    val lifecycle: SharedFlow<DownloadEvent> = _lifecycle.asSharedFlow()

    /**
     * Non-suspending so it can be called from a worker, which has no scope to
     * spare and no reason to wait for a UI that may not exist.
     */
    fun emit(event: DownloadEvent) {
        _events.tryEmit(event)
        // Only events that can change the set of running downloads reach the
        // poller. Progress is the exception: it fires per page, and waking the
        // poller on it would undo the saving this signal exists to make.
        if (event !is DownloadEvent.Progress) _lifecycle.tryEmit(event)
    }
}

/** Something a download did that the user should hear about. */
sealed interface DownloadEvent {

    /**
     * A download was accepted and queued.
     *
     * Sent once, when the work is enqueued -- not per page. The card's progress
     * ring already reports the transfer; a notice per page would be noise.
     */
    data class Started(val galleryId: Long) : DownloadEvent

    /**
     * A page landed. Internal bookkeeping, never shown to the user.
     *
     * It exists so that per-page progress does not have to be inferred from
     * WorkManager by a timer. [DownloadEvents.lifecycle] filters it out, because a
     * listener that only cares whether a download started or stopped would
     * otherwise wake once per page for no reason.
     *
     * Nothing in the UI subscribes to this yet; the card reads progress from
     * `WorkInfo` on a tick, which is accurate enough because a page takes far
     * longer than the tick. It is emitted so that a future revision can drive the
     * ring from here instead and drop the timer entirely.
     */
    data class Progress(val galleryId: Long) : DownloadEvent

    /** Every page is on disk. */
    data class Completed(val galleryId: Long) : DownloadEvent

    /**
     * The download stopped without finishing.
     *
     * @param unreachable true when the cause was the server being unreachable --
     *   which is the one failure the user can actually do something about, so it
     *   gets different wording and mentions retrying.
     */
    data class Failed(
        val galleryId: Long,
        val unreachable: Boolean,
    ) : DownloadEvent

    /**
     * The user stopped it.
     *
     * Separate from [Failed] because it is not a failure: nothing went wrong, and
     * telling someone their download "failed" after they cancelled it is confusing.
     */
    data class Cancelled(val galleryId: Long) : DownloadEvent
}
