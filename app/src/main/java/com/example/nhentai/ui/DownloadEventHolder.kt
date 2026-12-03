package com.example.nhentai.ui

import androidx.lifecycle.ViewModel
import com.example.nhentai.data.download.DownloadEvent
import com.example.nhentai.data.download.DownloadEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Exposes the download event flow to the root composable.
 *
 * The flow itself lives in a `@Singleton` repository-side object, because the
 * worker emits into it with no UI in scope. This adds nothing but a view model so
 * the root can obtain it through `hiltViewModel()` like every other screen does,
 * rather than being handed the singleton directly and having to care about its
 * lifetime.
 */
@HiltViewModel
class DownloadEventHolder @Inject constructor(
    downloadEvents: DownloadEvents,
) : ViewModel() {

    val events: Flow<DownloadEvent> = downloadEvents.events
}
