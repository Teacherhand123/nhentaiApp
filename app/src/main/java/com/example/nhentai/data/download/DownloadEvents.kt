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

    /**
     * Non-suspending so it can be called from a worker, which has no scope to
     * spare and no reason to wait for a UI that may not exist.
     */
    fun emit(event: DownloadEvent) {
        _events.tryEmit(event)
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
