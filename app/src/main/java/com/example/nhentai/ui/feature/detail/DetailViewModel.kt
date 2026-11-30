package com.example.nhentai.ui.feature.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.local.download.DownloadMeta
import com.example.nhentai.data.local.download.DownloadMetaStore
import com.example.nhentai.data.local.download.DownloadPaths
import com.example.nhentai.data.preferences.ReadingProgressStore
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.GalleryPage
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind
import com.example.nhentai.domain.repository.AccountRepository
import com.example.nhentai.domain.repository.DownloadRepository
import com.example.nhentai.domain.repository.GalleryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Gallery detail: metadata, tags, favorite state and the reader entry point.
 *
 * Network budget on a cold open is two requests, by design:
 * 1. `GET /galleries/{id}?include=favorite` — everything except tag names
 * 2. `GET /tags/ids?ids=...` — one batched lookup for every `tag_id`
 */
@HiltViewModel
class DetailViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val accountRepository: AccountRepository,
    private val downloadRepository: DownloadRepository,
    private val downloadMetaStore: DownloadMetaStore,
    private val downloadPaths: DownloadPaths,
    private val readingProgress: ReadingProgressStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val galleryId: Long = savedStateHandle.get<Long>(ARG_GALLERY_ID) ?: 0L

    /**
     * True when opened from the downloads screen.
     *
     * That screen exists to read what is already on disk, so its detail view
     * suppresses everything that needs the network -- the related strip above all,
     * which offline would be a row of unloadable covers.
     */
    private val isOffline: Boolean = savedStateHandle.get<Boolean>(ARG_OFFLINE) ?: false

    private val _uiState = MutableStateFlow(DetailUiState(isOffline = isOffline))
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DetailEffect>(Channel.BUFFERED)
    val effects: Flow<DetailEffect> = _effects.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                isSignedIn = accountRepository.isSignedIn(),
            )
        }

        viewModelScope.launch {
            if (isOffline) {
                // Opened from the downloads tab, so the saved metadata is the
                // source. No request is made: this screen exists to read what is on
                // disk, and it has to open with the radio off.
                val saved = withContext(Dispatchers.IO) { downloadMetaStore.read(galleryId) }

                if (saved != null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            detail = saved.toDetail(),
                            tags = saved.tags.associate { tag ->
                                tag.id to Tag(
                                    id = tag.id,
                                    type = TagKind.fromApi(tag.type),
                                    name = tag.name,
                                    slug = tag.slug,
                                    // Neither is stored: a usage count would be
                                    // stale the moment it was written, and a
                                    // description is kilobytes of prose that
                                    // browsing offline never needs.
                                    count = 0,
                                    description = null,
                                )
                            },
                            // Always empty offline; see the note on the field.
                            related = emptyList(),
                            error = null,
                        )
                    }
                    refreshDownloadState()
                    observeReadingProgress()
                } else {
                    // No metadata: the folder was removed while this screen was
                    // queued, or this is not actually a download. Either way there
                    // is nothing to show offline, so fall through to the network.
                    loadFromNetwork()
                }
            } else {
                // Opened by browsing: stream it, exactly as before. The disk is not
                // consulted, so a gallery that also happens to be saved looks no
                // different here than one that is not.
                loadFromNetwork()
            }
        }
    }

    private suspend fun loadFromNetwork() {
        // One request for the whole screen.
        //
        // `include=comments,related,favorite` returns the tag objects, the
        // related galleries and the favourite flag together, so there is nothing
        // to fan out afterwards. The old code issued a second call for `related`
        // and a third for tag names even though both were already in this payload.
        galleryRepository.getGalleryDetail(galleryId).fold(
            onSuccess = { detail ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        detail = detail,
                        related = detail.related.orEmpty(),
                        error = null,
                    )
                }
                refreshDownloadState()
                observeReadingProgress()
            },
            onFailure = { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = throwable as? ApiException ?: ApiException.Unknown(throwable),
                    )
                }
            },
        )
    }

    /**
     * Re-reads whether this gallery is already on disk.
     *
     * Separate from [load] so it can be called after a download finishes without
     * refetching the whole detail payload.
     */
    fun refreshDownloadState() {
        viewModelScope.launch {
            val downloaded = downloadRepository.isDownloaded(galleryId)
            _uiState.update { it.copy(isDownloaded = downloaded) }
        }
    }

    /**
     * Queues this gallery for offline reading.
     *
     * The repository returns as soon as the work is queued, not when the pages have
     * arrived -- the downloads screen is where progress is watched, and blocking
     * this screen on a multi-hundred-page transfer would be wrong.
     *
     * It can still fail immediately, though: `download` checks that the server is
     * reachable before queueing, so a device whose proxy has gone away finds out
     * here rather than through a worker that silently gives up later.
     */
    fun download() {
        val state = _uiState.value
        if (state.isDownloadStarting || state.isDownloaded || state.detail == null) return

        _uiState.update { it.copy(isDownloadStarting = true) }

        viewModelScope.launch {
            downloadRepository.download(galleryId).fold(
                onSuccess = {
                    _uiState.update { it.copy(isDownloadStarting = false) }
                    _effects.send(
                        DetailEffect.ShowMessage("Download queued — see the Downloads tab"),
                    )
                },
                onFailure = { throwable ->
                    _uiState.update { it.copy(isDownloadStarting = false) }
                    _effects.send(DetailEffect.ShowMessage(throwable.downloadFailureMessage()))
                },
            )
        }
    }

    fun toggleJapaneseTitle() {
        _uiState.update { it.copy(showJapaneseTitle = !it.showJapaneseTitle) }
    }

    /**
     * Flips the favorite state.
     *
     * The button is disabled while the request is in flight so rapid taps cannot
     * desynchronise the client from the server; the server's response is
     * authoritative and overwrites the optimistic value on completion.
     */
    fun toggleFavorite() {
        val state = _uiState.value
        if (state.isFavoriteUpdating || state.detail == null) return

        if (!accountRepository.isSignedIn()) {
            viewModelScope.launch {
                _effects.send(DetailEffect.ShowMessage("Sign in to save favorites"))
            }
            return
        }

        val target = !state.isFavorited
        _uiState.update { it.copy(isFavoriteUpdating = true) }

        viewModelScope.launch {
            galleryRepository.setFavorite(galleryId, target).fold(
                onSuccess = { favorited ->
                    _uiState.update { current ->
                        val detail = current.detail ?: return@update current
                        val delta = if (favorited) 1 else -1
                        current.copy(
                            isFavoriteUpdating = false,
                            detail = detail.copy(
                                isFavorited = favorited,
                                favoriteCount = (detail.favoriteCount + delta).coerceAtLeast(0),
                            ),
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.update { it.copy(isFavoriteUpdating = false) }
                    val message = when (val error = throwable as? ApiException) {
                        is ApiException.Unauthorized -> "Not allowed to favorite this gallery"
                        is ApiException.RateLimited -> "Too many requests, try again shortly"
                        else -> error?.message ?: "Could not update favorite"
                    }
                    _effects.send(DetailEffect.ShowMessage(message))
                },
            )
        }
    }

    /**
     * Opens the reader.
     *
     * With no argument, continues from where this gallery was left -- that is what
     * the Read button means once it shows a page number. A page tapped in the
     * preview strip passes its own number and opens there instead.
     */
    fun openReader(page: Int? = null) {
        val target = page ?: _uiState.value.resumePage ?: 1
        viewModelScope.launch {
            _effects.send(DetailEffect.OpenReader(galleryId, target, offline = isOffline))
        }
    }

    /**
     * Mirrors the remembered page into the UI state, for as long as this screen lives.
     *
     * Collected rather than read once, because the value is written by the reader as
     * it is torn down -- at the same moment this screen resumes. A single read races
     * that write and usually arrives first, so the button would show the position
     * from the previous visit and stay wrong until the screen was reopened. Watching
     * the flow means the label corrects itself either way.
     *
     * Started once; repeat calls are no-ops.
     */
    fun observeReadingProgress() {
        if (progressJob?.isActive == true) return

        progressJob = viewModelScope.launch {
            readingProgress.all.collect { progress ->
                val mine = progress[galleryId]
                _uiState.update {
                    it.copy(
                        resumePage = mine?.page,
                        isFinished = mine?.isFinished == true,
                    )
                }
            }
        }
    }

    /** Background observer of the progress store, kept so it is started only once. */
    private var progressJob: Job? = null

    /**
     * Builds a screen's worth of detail from the saved metadata.
     *
     * The pages come from the folder, with no URLs -- this gallery is being read
     * offline, so there is nothing for a URL to point at that the file does not
     * already provide. Everything the API would have supplied that is not stored
     * (cover dimensions, comment count, favourite flag) is left at its neutral
     * value, which the screen renders as "absent" rather than guessing.
     */
    private fun DownloadMeta.toDetail(): GalleryDetail {
        val pages = downloadPaths.existingPages(galleryId)
            .filterValues { it.length() > 0 }
            .toSortedMap()
            .map { (number, _) ->
                GalleryPage(
                    number = number,
                    // Unused offline: the reader only needs the number to find
                    // the file.
                    imageUrl = "",
                    thumbnailUrl = "",
                    width = 0,
                    height = 0,
                    thumbnailWidth = 0,
                    thumbnailHeight = 0,
                )
            }

        return GalleryDetail(
            id = galleryId,
            mediaId = mediaId,
            title = title.english,
            japaneseTitle = title.japanese,
            prettyTitle = title.pretty,
            coverUrl = "",
            thumbnailUrl = "",
            coverWidth = 0,
            coverHeight = 0,
            scanlator = "",
            uploadDateEpochSeconds = uploadDateEpochSeconds,
            pageCount = pageCount,
            favoriteCount = favoriteCount,
            pages = pages,
            tags = emptyList(),
            isFavorited = null,
            comments = null,
            commentCount = null,
            related = null,
        )
    }

    companion object {
        /** Must match the navigation argument name in the graph. */
        const val ARG_GALLERY_ID = "gallery_id"

        /** Present and true when the screen was opened from the downloads tab. */
        const val ARG_OFFLINE = "offline"
    }
}

/**
 * Message for a download that could not be started.
 *
 * The transport failure is not shown verbatim: "Failed to connect to /127.0.0.1"
 * says nothing to anyone who is not debugging, whereas naming the likely cause
 * does. Everything else keeps its own message, since the repository already
 * phrases its failures for humans.
 */
private fun Throwable.downloadFailureMessage(): String = when (this) {
    is java.net.ConnectException,
    is java.net.NoRouteToHostException,
    is java.net.SocketTimeoutException,
    is java.net.SocketException,
    -> "Cannot reach the server. Check your connection or proxy."

    else -> message ?: "Could not start download"
}
