package com.example.nhentai.ui.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.repository.ConfigRepository
import com.example.nhentai.domain.repository.GalleryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
 * Home screen: one page of galleries at a time, with explicit navigation.
 *
 * Pagination is deliberate rather than infinite-scroll. The API is offset-paged
 * over ~664k galleries, so continuous scrolling shifts the window between page
 * loads and the same gallery can appear twice. One page per request keeps the
 * result addressable: the user always knows which page they are on, and going
 * back to a page shows exactly what it showed before.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val configRepository: ConfigRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects: Flow<HomeEffect> = _effects.receiveAsFlow()

    /** Tracks the in-flight page request so a fast tap cannot interleave two. */
    private var pageJob: Job? = null

    init {
        loadConfig()
        loadPage(page = 1)
    }

    private fun loadConfig() {
        viewModelScope.launch {
            configRepository.refresh().fold(
                onSuccess = {
                    _uiState.update { it.copy(configReady = true, configError = null) }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update { it.copy(configReady = false, configError = error) }
                },
            )
        }
    }

    fun selectTab(tab: HomeTab) {
        if (_uiState.value.selectedTab == tab) return
        _uiState.update { it.copy(selectedTab = tab) }
        loadPage(page = 1)
    }

    /** Loads [page], cancelling any request already in flight. */
    fun loadPage(page: Int) {
        val target = page.coerceIn(1, _uiState.value.totalPages.coerceAtLeast(1))
        if (pageJob?.isActive == true && target == _uiState.value.currentPage) return

        pageJob?.cancel()

        val state = _uiState.value
        val isFirstLoad = state.galleries.isEmpty()

        _uiState.update {
            it.copy(
                // A page jump keeps the current grid on screen so the layout does
                // not collapse into a spinner while the request is in flight.
                isLoading = isFirstLoad,
                isPageLoading = !isFirstLoad,
                error = null,
            )
        }

        pageJob = viewModelScope.launch {
            val result = when (state.selectedTab) {
                HomeTab.LATEST -> galleryRepository.getLatestGalleries(
                    page = target,
                    perPage = PAGE_SIZE,
                )

                HomeTab.POPULAR -> loadPopularAsPage(target)
            }

            result.fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            currentPage = paged.page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            galleries = paged.items.distinctBy { gallery -> gallery.id },
                            isLoading = false,
                            isPageLoading = false,
                            error = null,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPageLoading = false,
                            error = error,
                        )
                    }
                    _effects.send(HomeEffect.ShowMessage(error.userMessage()))
                },
            )
        }
    }

    fun goToNextPage() = _uiState.value.let { loadPage(it.currentPage + 1) }

    fun goToPreviousPage() = _uiState.value.let { loadPage(it.currentPage - 1) }

    fun goToFirstPage() = loadPage(1)

    fun goToLastPage() = loadPage(_uiState.value.totalPages)

    fun retry() {
        if (_uiState.value.error?.isRetryable == true) {
            loadPage(_uiState.value.currentPage)
        } else {
            loadPage(1)
        }
    }

    fun retryConfig() {
        _uiState.update { it.copy(configError = null) }
        loadConfig()
    }

    /**
     * `/galleries/popular` returns a flat list with no pagination, so it is
     * presented as a single-page result to keep one paging model in the UI.
     */
    private suspend fun loadPopularAsPage(page: Int) =
        galleryRepository.getPopularGalleries().map { galleries ->
            com.example.nhentai.domain.model.Paged(
                items = galleries,
                page = 1,
                totalPages = 1,
                total = galleries.size,
            )
        }

    private fun ApiException.userMessage(): String = when (this) {
        is ApiException.RateLimited -> "Rate limited. Try again shortly."
        is ApiException.Network -> "No connection."
        is ApiException.NotFound -> "That page does not exist."
        else -> message
    }

    private companion object {
        /**
         * The API accepts up to 100 per page. Larger pages mean fewer requests
         * for the same browsing distance, and this screen no longer accumulates
         * pages, so the only cost is a slightly bigger single response.
         */
        const val PAGE_SIZE = 60
    }
}
