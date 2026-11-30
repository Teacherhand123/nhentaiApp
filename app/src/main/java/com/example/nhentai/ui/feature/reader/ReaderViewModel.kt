package com.example.nhentai.ui.feature.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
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
 * Reader screen: full-screen, page-by-page image viewing.
 *
 * Holds only page *metadata*. The bitmaps are decoded and cached by Coil, whose
 * memory cache is bounded, so the number of pages does not drive memory use —
 * only the number of pages visible at once does.
 */
@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    val preferences: com.example.nhentai.data.preferences.ReaderPreferences,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val galleryId: Long = savedStateHandle.get<Long>(ARG_GALLERY_ID) ?: 0L
    private val startPage: Int = (savedStateHandle.get<Int>(ARG_PAGE) ?: 1).coerceAtLeast(1)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ReaderEffect>(Channel.BUFFERED)
    val effects: Flow<ReaderEffect> = _effects.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update { it.copy(isLoading = true, error = null) }

        viewModelScope.launch {
            galleryRepository.getGalleryDetail(galleryId).fold(
                onSuccess = { detail ->
                    val pages = detail.pages
                    // Clamp: the caller may ask for a page beyond the end if the
                    // gallery changed since the detail screen was rendered.
                    val index = (startPage - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            pages = pages,
                            currentIndex = index,
                            galleryTitle = detail.title,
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

    /** Called by the pager as the user settles on a new page. */
    fun onPageChanged(index: Int) {
        _uiState.update { current ->
            if (index == current.currentIndex) current else current.copy(currentIndex = index)
        }
    }

    /** Taps on the artwork toggle the immersive mode. */
    fun toggleImmersive() {
        _uiState.update { it.copy(isImmersive = !it.isImmersive) }
    }

    fun showMessage(message: String) {
        viewModelScope.launch { _effects.send(ReaderEffect.ShowMessage(message)) }
    }

    companion object {
        const val ARG_GALLERY_ID = "gallery_id"
        const val ARG_PAGE = "page"
    }
}
