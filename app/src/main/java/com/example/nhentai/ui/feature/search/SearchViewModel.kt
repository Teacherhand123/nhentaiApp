package com.example.nhentai.ui.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import com.example.nhentai.data.mapper.toDomain
import com.example.nhentai.data.remote.NhentaiApi
import com.example.nhentai.data.remote.apiCall
import com.example.nhentai.data.repository.ImageUrlBuilderProvider
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.repository.GalleryRepository
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.domain.search.SearchQueryParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * Drives the search screen.
 *
 * The interesting part is that typing must not become one request per keystroke:
 * `/search` allows ten a minute anonymously, so an impatient typist would exhaust
 * the budget before finishing a word. Text is therefore debounced and only
 * re-queried when it actually differs from what produced the current results.
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    /** Text after parsing and debouncing; this is what the pager follows. */
    private val submitted = MutableStateFlow(Submitted(query = "", sort = GallerySortOrder.DATE))

    /**
     * Results for the current submission.
     *
     * `flatMapLatest` cancels the previous paging source when the query changes,
     * which is what stops a slow request for an abandoned query from overwriting
     * results for the current one.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val results: Flow<PagingData<Gallery>> = submitted
        .debounce(DEBOUNCE_MILLIS)
        .distinctUntilChanged()
        .flatMapLatest { current ->
            if (current.query.isBlank()) {
                flowOf(PagingData.empty())
            } else {
                Pager(
                    config = PagingConfig(
                        pageSize = PAGE_SIZE,
                        // One screen ahead: search results are read by scrolling
                        // past them, not jumped through, and each prefetched page
                        // costs one of ten requests a minute.
                        prefetchDistance = PAGE_SIZE,
                        enablePlaceholders = false,
                        initialLoadSize = PAGE_SIZE,
                    ),
                    pagingSourceFactory = {
                        SearchPagingSource(
                            fetch = { page ->
                                // The search endpoint has no per_page parameter, so
                                // the page size is whatever the server decides;
                                // PagingConfig only controls how often we ask.
                                galleryRepository.search(
                                    query = current.query,
                                    sort = current.sort,
                                    page = page,
                                )
                            },
                        )
                    },
                ).flow
            }
        }
        .cachedIn(viewModelScope)

    /** Called on every keystroke. */
    fun onQueryChange(raw: String) {
        val parsed = SearchQueryParser.parse(raw)
        _uiState.update { state ->
            state.copy(
                query = raw,
                parsed = parsed,
                // A query with a syntax error is not sent: it would return
                // nothing and the user would think the search simply had no
                // matches, rather than that the term was malformed.
                hasSearched = state.hasSearched,
            )
        }

        if (!parsed.isValid) return
        submitted.value = submitted.value.copy(query = raw.trim())
        _uiState.update { it.copy(activeQuery = raw.trim(), hasSearched = raw.isNotBlank()) }
    }

    fun onSortChange(sort: GallerySortOrder) {
        if (sort == _uiState.value.sort) return
        _uiState.update { it.copy(sort = sort) }
        submitted.value = submitted.value.copy(sort = sort)
    }

    /**
     * Applies one of the syntax hints.
     *
     * Appends rather than replaces, so a hint is useful partway through a query
     * instead of only at the start.
     */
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

    private data class Submitted(val query: String, val sort: GallerySortOrder)

    private companion object {
        /**
         * Long enough that a fast typist is not re-queried mid-word, short enough
         * that the results feel like they follow the input.
         */
        const val DEBOUNCE_MILLIS = 400L

        /**
         * 25 is the server default and divides evenly into the page numbering;
         * asking for more would not reduce the number of requests, only the
         * number of pages the user can reach.
         */
        const val PAGE_SIZE = 25
    }
}
