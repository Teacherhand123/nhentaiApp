package com.example.nhentai.ui.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.repository.GalleryRepository
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.domain.search.SearchQueryParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Drives the search screen.
 *
 * Typing must not become one request per keystroke: `/search` allows ten a minute
 * anonymously, so an impatient typist would exhaust the budget before finishing a
 * word. Input is therefore turned into a request only after [DEBOUNCE_MILLIS] of
 * quiet, and only when it differs from what produced the current results.
 *
 * Results are paged explicitly rather than through Paging 3. The endpoint is
 * offset-paged, so an endless list would shift the window between requests and
 * duplicate entries -- and a page bar needs a page count, which Paging does not
 * model.
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        // A query passed on the route -- tapping a tag, for instance -- is applied
        // here rather than through the debounce: it is a completed query, not
        // something being typed, so waiting 400ms would just be a pause before the
        // results the user already asked for.
        val initial = SearchRouteArgs.query(savedStateHandle)
        if (initial.isNotBlank()) {
            val parsed = SearchQueryParser.parse(initial)
            _uiState.update { it.copy(query = initial, parsed = parsed) }
            if (parsed.isValid) {
                load(page = 1, query = initial.trim(), sort = GallerySortOrder.DATE)
            }
        }
    }

    /** The debounce timer for the current edit; cancelled on every keystroke. */
    private var debounceJob: Job? = null

    /** The in-flight page load, cancelled when the query changes under it. */
    private var loadJob: Job? = null

    /**
     * Called on every keystroke.
     *
     * Parsing happens immediately -- highlighting must track typing -- but the
     * request waits for the debounce.
     */
    fun onQueryChange(raw: String) {
        val parsed = SearchQueryParser.parse(raw)
        _uiState.update { it.copy(query = raw, parsed = parsed) }

        debounceJob?.cancel()

        if (raw.isBlank()) {
            // Clearing the field is a deliberate act; drop straight back to the
            // syntax hints rather than leaving stale results behind.
            loadJob?.cancel()
            _uiState.update {
                it.copy(
                    activeQuery = "",
                    galleries = emptyList(),
                    currentPage = 1,
                    totalPages = 1,
                    isLoading = false,
                    isPageLoading = false,
                    error = null,
                    hasSearched = false,
                )
            }
            return
        }

        // A malformed query is not sent: it would return nothing and the user
        // would read that as "no matches" rather than "the term is wrong".
        if (!parsed.isValid) {
            loadJob?.cancel()
            _uiState.update { it.copy(isLoading = false, isPageLoading = false) }
            return
        }

        debounceJob = viewModelScope.launch {
            delay(DEBOUNCE_MILLIS)
            // Retyping the same query must not spend another request.
            if (raw.trim() == _uiState.value.activeQuery &&
                _uiState.value.galleries.isNotEmpty()
            ) {
                return@launch
            }
            load(page = 1, query = raw.trim(), sort = _uiState.value.sort)
        }
    }

    fun onSortChange(sort: GallerySortOrder) {
        if (sort == _uiState.value.sort) return
        _uiState.update { it.copy(sort = sort) }

        val current = _uiState.value
        // Changing the order only makes sense once there is a query to reorder.
        if (current.activeQuery.isNotBlank()) {
            load(page = 1, query = current.activeQuery, sort = sort)
        }
    }

    fun goToFirstPage() = goToPage(1)
    fun goToPreviousPage() = goToPage(_uiState.value.currentPage - 1)
    fun goToNextPage() = goToPage(_uiState.value.currentPage + 1)
    fun goToLastPage() = goToPage(_uiState.value.totalPages)

    /**
     * Jumps to [page], ignoring out-of-range and duplicate requests.
     *
     * Public as well as used by the four navigation buttons: the page label is
     * tappable and can carry any number the user typed, so that path needs the same
     * guard.
     */
    fun goToPage(page: Int) {
        val state = _uiState.value
        if (state.isPageLoading || page < 1 || page > state.totalPages) return
        if (page == state.currentPage) return
        if (state.activeQuery.isBlank()) return
        load(page = page, query = state.activeQuery, sort = state.sort)
    }

    /** Retries whatever failed last. */
    fun retry() {
        val state = _uiState.value
        if (state.activeQuery.isBlank()) return
        load(page = state.currentPage, query = state.activeQuery, sort = state.sort)
    }

    /** Applies one of the syntax hints, appending to whatever is already there. */
    fun applyExample(example: String) {
        val current = _uiState.value.query
        val next = when {
            current.isBlank() -> example
            current.endsWith(" ") -> current + example
            else -> "$current $example"
        }
        onQueryChange(next)
    }

    fun clear() = onQueryChange("")

    /**
     * Fetches one page.
     *
     * Cancels any request still in flight so a slow answer for an abandoned query
     * cannot land on top of the current one -- which would show results that do
     * not match the text in the field.
     */
    private fun load(page: Int, query: String, sort: GallerySortOrder) {
        loadJob?.cancel()

        // Distinguishes the first load of a query from a page jump: the first has
        // nothing to show and wants a spinner, the second keeps the old page
        // visible and only spins in the page bar.
        val isPageJump = _uiState.value.galleries.isNotEmpty() && page != 1
        _uiState.update {
            it.copy(
                isLoading = !isPageJump,
                isPageLoading = isPageJump,
                error = null,
                activeQuery = query,
                activeSort = sort,
            )
        }

        loadJob = viewModelScope.launch {
            galleryRepository.search(query = query, sort = sort, page = page).fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            galleries = paged.items,
                            currentPage = page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            isLoading = false,
                            isPageLoading = false,
                            hasSearched = true,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPageLoading = false,
                            hasSearched = true,
                            error = error as? ApiException ?: ApiException.Unknown(error),
                        )
                    }
                },
            )
        }
    }

    private companion object {
        /**
         * Long enough that a fast typist is not re-queried mid-word, short enough
         * that results feel like they follow the input.
         */
        const val DEBOUNCE_MILLIS = 400L
    }
}

/**
 * Reads the query out of the navigation arguments, if this instance was opened
 * with one.
 *
 * Kept out of the constructor body: the tab destination has no such argument, so
 * the lookup has to tolerate its absence rather than assert it.
 */
private object SearchRouteArgs {
    fun query(handle: SavedStateHandle): String {
        val raw = handle.get<String>(com.example.nhentai.ui.navigation.Destination.SearchQuery.ARG_QUERY)
        return com.example.nhentai.ui.navigation.Destination.SearchQuery.decode(raw)
    }
}
