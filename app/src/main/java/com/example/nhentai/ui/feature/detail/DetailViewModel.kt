package com.example.nhentai.ui.feature.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.repository.AccountRepository
import com.example.nhentai.domain.repository.GalleryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val galleryId: Long = savedStateHandle.get<Long>(ARG_GALLERY_ID) ?: 0L

    private val _uiState = MutableStateFlow(DetailUiState())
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
            // One request for the whole screen.
            //
            // `include=comments,related,favorite` returns the tag objects, the
            // related galleries and the favourite flag together, so there is
            // nothing to fan out afterwards. The old code issued a second call for
            // `related` and a third for tag names even though both were already in
            // this payload.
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

    fun openReader(page: Int = 1) {
        viewModelScope.launch {
            _effects.send(DetailEffect.OpenReader(galleryId, page))
        }
    }

    companion object {
        /** Must match the navigation argument name in the graph. */
        const val ARG_GALLERY_ID = "gallery_id"
    }
}
