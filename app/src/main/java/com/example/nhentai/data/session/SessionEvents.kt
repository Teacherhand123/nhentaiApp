package com.example.nhentai.data.session

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-shot announcements about the session, for the UI to react to anywhere.
 *
 * Exists because a session can end on any screen: the user might be tapping
 * favourite on a detail page when the refresh token turns out to be dead. That
 * screen has no business owning a "your session ended" dialogue -- it is a global
 * fact, and the root of the app is the only place that can show it wherever the
 * user happens to be.
 *
 * A shared flow with no replay: an event matters to whoever is on screen when it
 * happens, and re-delivering it after a configuration change would double up the
 * message.
 */
@Singleton
class SessionEvents @Inject constructor() {

    private val _events = MutableSharedFlow<SessionEvent>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    /** Non-suspending so it can be called from a repository or an interceptor. */
    fun emit(event: SessionEvent) {
        _events.tryEmit(event)
    }
}

/** Things that can happen to the session worth telling the user about. */
sealed interface SessionEvent {

    /**
     * The credential was rejected and could not be refreshed.
     *
     * The user has to sign in again; the app is otherwise usable.
     */
    data object Expired : SessionEvent
}
