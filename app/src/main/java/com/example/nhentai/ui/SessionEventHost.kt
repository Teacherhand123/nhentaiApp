package com.example.nhentai.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.R
import com.example.nhentai.data.session.SessionEvent
import com.example.nhentai.data.session.SessionEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

/**
 * Surfaces session events that happen while the user is somewhere unrelated.
 *
 * A session can end on any screen -- typically while tapping favourite on a
 * detail page, where the request is the first thing to touch the credential in a
 * long time. That screen has no way to know the failure was an expired session
 * rather than a network blip, and no business owning the message. So the events
 * are collected once at the root and shown over whatever is on screen.
 */
@HiltViewModel
class SessionEventViewModel @Inject constructor(
    sessionEvents: SessionEvents,
) : ViewModel() {

    val events: Flow<SessionEvent> = sessionEvents.events

    init {
        // Nothing to do here yet; the flow is exposed for the host to collect.
        events
            .onEach { }
            .launchIn(viewModelScope)
    }
}

/**
 * Collects session events and shows them.
 *
 * The message names the place to fix it rather than just stating the failure, and
 * stays up long enough to read: a session ending is not something to catch out of
 * the corner of the eye.
 */
@Composable
fun SessionEventHost(
    events: Flow<SessionEvent>,
    snackbarHostState: SnackbarHostState,
) {
    // Read during composition so the wording follows the selected language; the
    // effect below is keyed on it so a change re-subscribes rather than showing a
    // notice in the language that was current when the flow was first collected.
    val expiredMessage = stringResource(R.string.session_expired_message)

    LaunchedEffect(events, expiredMessage) {
        events.collect { event ->
            when (event) {
                SessionEvent.Expired -> snackbarHostState.showSnackbar(
                    message = expiredMessage,
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }
}
