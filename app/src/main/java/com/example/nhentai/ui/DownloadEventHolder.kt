package com.example.nhentai.ui

import androidx.lifecycle.ViewModel
import com.example.nhentai.data.download.DownloadEvent
import com.example.nhentai.data.download.DownloadEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Hands [DownloadEvents] to the root of the UI.
 *
 * A view model only because `hiltViewModel()` is how a composable obtains an
 * injected singleton without reaching into the DI graph by hand. It owns no state
 * and cancels nothing: the flow is the singleton's own, and its lifetime is the
 * process's, which is exactly right for events that outlive every screen.
 */
@HiltViewModel
class DownloadEventHolder @Inject constructor(
    downloadEvents: DownloadEvents,
) : ViewModel() {

    val events: Flow<DownloadEvent> = downloadEvents.events
}
