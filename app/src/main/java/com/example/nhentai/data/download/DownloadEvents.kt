package com.example.nhentai.data.download

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicInteger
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
 * # What reaches the user, and why the queue can now afford it
 *
 * A revision once announced all four stages. A batch of five taps produced ten
 * notices, which queued faster than a person could dismiss them -- but the
 * failure was in the queue, not in the decision to speak: identical messages were
 * colliding on a content-based identity, so some were swallowed and others
 * re-armed forever. The channel was then reduced to a bare `Unit` -- no message at
 * all -- to make the stream stop, which threw away the one outcome a user cannot
 * learn any other way.
 *
 * With [com.example.nhentai.ui.component.BannerMessage.id] fixing the identity,
 * the full life cycle can be announced again: [DownloadEvent.Started],
 * [DownloadEvent.Completed], [DownloadEvent.Failed] and [DownloadEvent.Cancelled].
 * The queue is what makes a burst safe, and the messages still do not repeat
 * themselves:
 *
 * - Starting is reported once per gallery, when the work is enqueued -- never per
 *   page.
 * - A failure is reported, but only the *final* one. A `Result.retry()` will run
 *   again, and annоuncing it would report a decision nobody has made yet.
 * - Cancelling is reported so the end of the download is not left unsaid; the
 *   wording and tone mark it as something the user asked for rather than a fault.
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

    /** Announces an outcome to the user. Carries only what a banner can say. */
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    private val _lifecycle = MutableSharedFlow<Unit>(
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
     */
    val lifecycle: SharedFlow<Unit> = _lifecycle.asSharedFlow()

    private val activeObservers = AtomicInteger(0)

    /**
     * True while at least one collector is actively observing download progress
     * (e.g. the Downloads screen is open). Workers skip intermediate WorkManager
     * `setProgress` writes when this is false to avoid idle SQLite churn.
     */
    val hasActiveObservers: Boolean
        get() = activeObservers.get() > 0

    fun registerObserver() {
        activeObservers.incrementAndGet()
    }

    fun unregisterObserver() {
        activeObservers.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
    }

    /**
     * Non-suspending so it can be called from a worker, which has no scope to
     * spare and no reason to wait for a UI that may not exist.
     *
     * Every call wakes the progress poller. Passing [event] additionally shows a
     * banner, which is why most callers pass nothing.
     */
    fun emit(event: DownloadEvent? = null) {
        if (event != null) _events.tryEmit(event)
        _lifecycle.tryEmit(Unit)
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
     * The user stopped it.
     *
     * Kept separate from [Failed] because it is not a failure: nothing went wrong,
     * and telling someone their download "failed" after they cancelled it is
     * confusing -- the same reason the tone differs.
     */
    data class Cancelled(val galleryId: Long) : DownloadEvent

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
}
