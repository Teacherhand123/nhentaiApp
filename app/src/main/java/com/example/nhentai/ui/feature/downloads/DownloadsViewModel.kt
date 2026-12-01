package com.example.nhentai.ui.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.domain.model.DownloadProgress
import com.example.nhentai.domain.model.DownloadedGallery
import com.example.nhentai.domain.repository.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One cell of the downloads grid.
 *
 * Both a finished download and one in flight are drawn by the same card with the
 * same badge in the same corner, so the grid merges the two sources into a single
 * shape rather than switching on type inside the item composable. What the screen
 * needs from either is the same: a cover, a title, a page count, and whether the
 * gallery can be opened.
 */
data class DownloadEntry(
    val galleryId: Long,
    val title: String,
    /**
     * The gallery's first page on disk, drawn as the cover.
     *
     * Local by design: a downloaded gallery is meant to be browsable with no
     * connection, and a cover fetched over the network would leave every card
     * blank offline. Null while no page has landed yet.
     */
    val coverFile: java.io.File? = null,
    /**
     * Network cover, used only while [coverFile] does not exist yet.
     *
     * A download in flight has nothing on disk for its first page for a few
     * seconds, and a card with no image at all during that time looks broken.
     */
    val thumbnailUrl: String = "",
    /** Pages on disk. Equals [pageCount] once the download has finished. */
    val downloadedPages: Int,
    /** Total pages, or 0 while the coordinator has not reported it yet. */
    val pageCount: Int,
    /** Bytes on disk, or 0 while the download is still in flight. */
    val totalBytes: Long = 0,
    /** True while a coordinator is actually running for this gallery. */
    val isRunning: Boolean = false,
) {
    /** True when every page is present and the gallery can be read offline. */
    val isDownloaded: Boolean get() = pageCount > 0 && downloadedPages >= pageCount

    /**
     * True for a gallery that was interrupted and can be picked up again.
     *
     * These are the folders a dropped connection leaves behind: pages on disk, a
     * metadata file that does not claim completeness, and no worker running.
     * Without a card for them the pages would occupy space with no way to finish
     * or remove them.
     *
     * [pageCount] may be zero here. A folder rescued from an interrupted run that
     * never reached the API can only report how many pages it has, not how many it
     * needs -- the card shows a preparing state and still offers to resume, which
     * is the important part.
     */
    val isResumable: Boolean
        get() = !isRunning && !isDownloaded && (pageCount > 0 || downloadedPages > 0)

    /** True once a denominator exists, so progress can be drawn as a ring. */
    val isCountKnown: Boolean get() = pageCount > 0

    /** 0f..1f. */
    val fraction: Float
        get() = if (pageCount > 0) {
            (downloadedPages.toFloat() / pageCount).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Everything the downloads screen shows.
 *
 * Paged locally rather than by the server: the whole list is already on disk, but
 * a grid drawn from hundreds of folders allocates covers for all of them at once.
 * Paging keeps the same layout and the same page bar as Home and Favourites while
 * only composing what fits on the current page.
 */
data class DownloadsUiState(
    /** Every entry, in display order, before paging. */
    val allEntries: List<DownloadEntry> = emptyList(),
    val currentPage: Int = 1,
    /**
     * Everything on disk, summed.
     *
     * Per-gallery sizes are drawn on the cards; this total is what the storage
     * section of settings will compare against the user's chosen limit, so it is
     * computed here rather than left for that screen to re-walk the tree.
     */
    val totalBytes: Long = 0,
    /** True while a manual refresh is reading the folders. */
    val isRefreshing: Boolean = false,
) {
    val totalPages: Int
        get() = if (allEntries.isEmpty()) 1 else (allEntries.size + PAGE_SIZE - 1) / PAGE_SIZE

    /** The slice the grid draws. */
    val entries: List<DownloadEntry>
        get() {
            val page = currentPage.coerceIn(1, totalPages)
            val from = (page - 1) * PAGE_SIZE
            return allEntries.drop(from).take(PAGE_SIZE)
        }

    val isEmpty: Boolean get() = allEntries.isEmpty()


    companion object {
        /** Cards per page: two columns, ten rows. */
        const val PAGE_SIZE = 20
    }
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val _effects = Channel<DownloadsEffect>(Channel.BUFFERED)
    val effects: Flow<DownloadsEffect> = _effects.receiveAsFlow()

    /**
     * The page the user is on.
     *
     * Held separately from the list because the list changes underneath it -- a
     * download finishing re-sorts the entries -- and the pagination must not jump
     * the user to a different page when that happens.
     */
    private val requestedPage = MutableStateFlow(1)

    /**
     * Galleries on disk.
     *
     * Subscribed separately from the progress feed, with a much longer grace
     * period, because the two have wildly different restart costs. Resubscribing
     * to this one re-walks every gallery folder; resubscribing to the progress
     * feed only restarts a poll of WorkManager's own queue.
     *
     * Sharing one timeout meant a five-second trip to another tab threw away a
     * fully-scanned list and paid for it again on return, for no reason: nothing
     * on disk could have changed in between, and if it had, the change signal
     * would have fired anyway.
     */
    private val savedGalleries: StateFlow<List<DownloadedGallery>> =
        downloadRepository.downloadedGalleries()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(SAVED_STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    /**
     * Galleries being downloaded right now.
     *
     * The short timeout is deliberate: this feed polls WorkManager twice a second,
     * so leaving it warm after the user has gone is pure waste.
     */
    private val runningDownloads: StateFlow<List<DownloadProgress>> =
        downloadRepository.activeDownloads()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(RUNNING_STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    /**
     * The screen's state, assembled from the two sources that answer its two
     * questions: the work queue for what is running, the filesystem for what is
     * saved. Both are projected onto [DownloadEntry] so the grid can draw them
     * with one card.
     */
    val uiState: StateFlow<DownloadsUiState> = combine(
        runningDownloads,
        savedGalleries,
        requestedPage,
    ) { active, completed, page ->
        val activeIds = active.mapTo(HashSet()) { it.galleryId }

        val all =
            // Running downloads first: those are the ones being watched.
            active.map { it.toEntry() } +
                // Then whatever is on disk -- finished galleries and the resumable
                // ones a dropped connection left behind. A gallery that is both on
                // disk and running is skipped, since its progress row already says
                // everything the card would.
                completed
                    .filterNot { it.galleryId in activeIds }
                    .map { it.toEntry() }

        val totalPages = if (all.isEmpty()) 1 else (all.size + PAGE_SIZE - 1) / PAGE_SIZE

        DownloadsUiState(
            allEntries = all,
            // Clamped here so a page that no longer exists after a deletion falls
            // back to the last real one instead of showing an empty grid.
            currentPage = page.coerceIn(1, totalPages),
            totalBytes = completed.sumOf { it.totalBytes },
        )
    }.stateIn(
        scope = viewModelScope,
        // The screen's own subscription is the only one, so this just holds the
        // combined state across a configuration change. The expensive upstream
        // work is governed by the two timeouts above.
        started = SharingStarted.WhileSubscribed(SAVED_STOP_TIMEOUT_MS),
        initialValue = DownloadsUiState(),
    )

    fun goToNextPage() = goTo(requestedPage.value + 1)
    fun goToPreviousPage() = goTo(requestedPage.value - 1)
    fun goToFirstPage() = goTo(1)
    fun goToLastPage() = goTo(uiState.value.totalPages)

    /** Jumps to a page the user typed. Range-checked here as well as by the bar. */
    fun goToPage(page: Int) = goTo(page)

    private fun goTo(page: Int) {
        val total = uiState.value.totalPages
        requestedPage.value = page.coerceIn(1, total)
    }

    /**
     * Re-reads the download folders.
     *
     * Currently unreferenced from the UI: the screen used to carry a refresh
     * button for this, and it was removed. The button's only purpose was to cover
     * folders changed by something *outside* this app, and on Android 11+ nothing
     * else can write to `Android/data/...` any more -- so it spent a 48dp FAB in
     * the corner to guard against something that cannot happen, and tapping it did
     * nothing visible in the ordinary case.
     *
     * Kept rather than deleted because pull-to-refresh is the natural place for
     * it, and the repository side ([DownloadRepository.refreshDownloads]) is
     * already in place for that.
     */
    fun refresh() {
        viewModelScope.launch {
            // Ignored by the repository, but it is what makes the list re-read
            // even though nothing visible was written.
            downloadRepository.refreshDownloads()
        }
    }

    fun cancel(galleryId: Long) {
        viewModelScope.launch {
            downloadRepository.cancel(galleryId).onFailure { error ->
                _effects.send(DownloadsEffect.ShowMessage(DownloadsMessage.CancelFailed))
            }
        }
    }

    /**
     * Picks an interrupted download back up.
     *
     * The pages already on disk are not re-fetched: the worker lists the folder
     * first and only asks for what is missing, so this is the same call as a fresh
     * download.
     *
     * Passing `restart = true` is the one thing that differs. A resumable card is by
     * definition a download that stopped, and the request behind it may still be
     * registered with WorkManager in a state that will never run again -- ENQUEUED
     * but never scheduled, which is what happens when the process is killed
     * mid-transfer and JobScheduler loses interest. Tapping play on such a card has
     * to replace that request, or the tap does nothing at all.
     *
     * A card with no work record behind it (the folder was left by an older build,
     * or the queue was pruned) is not affected either way: there is nothing to
     * replace.
     */
    fun resume(galleryId: Long) {
        viewModelScope.launch {
            downloadRepository.download(galleryId, restart = true).onFailure { error ->
                _effects.send(DownloadsEffect.ShowMessage(DownloadsMessage.ResumeFailed))
            }
        }
    }

    fun delete(galleryId: Long) {
        viewModelScope.launch {
            downloadRepository.delete(galleryId).onFailure { error ->
                _effects.send(DownloadsEffect.ShowMessage(DownloadsMessage.DeleteFailed))
            }
            // A deletion can empty the last page; step back so the grid is never
            // blank after removing the only card on it.
            stepBackIfPageEmptied()
        }
    }

    private fun stepBackIfPageEmptied() {
        val total = uiState.value.totalPages
        if (requestedPage.value > total) requestedPage.value = total
    }

    private companion object {
        /**
         * Grace period for the on-disk list.
         *
         * Long, because losing it means re-walking every gallery folder -- and
         * nothing outside this app can change those folders on Android 11+, so a
         * stale list has very little opportunity to be wrong. Long enough to
         * survive a rotation, a short trip to another tab, or a permission
         * dialog.
         */
        const val SAVED_STOP_TIMEOUT_MS = 30_000L

        /**
         * Grace period for the progress feed.
         *
         * Short, because this one polls WorkManager twice a second while it is
         * alive. A rotation is covered; leaving the screen is not.
         */
        const val RUNNING_STOP_TIMEOUT_MS = 2_000L

        const val PAGE_SIZE = DownloadsUiState.PAGE_SIZE
    }
}

/** A download in flight. Every page it claims is on disk already. */
private fun DownloadProgress.toEntry(): DownloadEntry = DownloadEntry(
    galleryId = galleryId,
    title = title,
    // The network cover, because a coordinator that has only just started has
    // nothing on disk yet -- see the field's note.
    thumbnailUrl = thumbnailUrl,
    downloadedPages = downloadedPages,
    pageCount = pageCount,
    // Not carried over: a size that grows while the transfer runs is not a size
    // the user can do anything with, and computing it meant walking the folder on
    // every poll. See the note on `progressFor` in the repository.
    totalBytes = 0,
    isRunning = true,
)

/**
 * A gallery with a metadata file.
 *
 * Normally that means finished, but a partial record is written when a download is
 * interrupted, so this may also describe a gallery that can be resumed. Whether it
 * is complete is derived from the page counts rather than assumed.
 */
private fun DownloadedGallery.toEntry(): DownloadEntry = DownloadEntry(
    galleryId = galleryId,
    title = title,
    coverFile = coverFile,
    downloadedPages = downloadedPages,
    pageCount = pageCount,
    totalBytes = totalBytes,
    isRunning = false,
)

sealed interface DownloadsEffect {
    data class ShowMessage(val message: DownloadsMessage) : DownloadsEffect
}

/**
 * The failures the downloads screen reports in a snackbar.
 *
 * Cases, not sentences: resolving them to text is the screen's job, so the wording
 * follows the selected language. The underlying message is deliberately dropped --
 * these three all say "the operation did not happen", and a stack-shaped
 * transport detail would not help anyone decide what to do next.
 */
enum class DownloadsMessage {
    CancelFailed,
    ResumeFailed,
    DeleteFailed,
}
