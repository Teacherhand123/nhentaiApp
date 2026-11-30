package com.example.nhentai.ui.feature.search

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.domain.search.ParsedQuery

/**
 * State of the search screen.
 *
 * The results are paged explicitly, matching Home, rather than through Paging 3.
 * Two reasons: the search endpoint is offset-paged, so an infinite list shifts the
 * window between requests and duplicates entries; and explicit paging is what
 * makes a page bar possible, which is how every other list in the app is
 * navigated.
 */
data class SearchUiState(
    /** Exactly what is in the text field. */
    val query: String = "",
    /** [query] after parsing; drives highlighting and validation. */
    val parsed: ParsedQuery = ParsedQuery(emptyList(), emptyList()),
    val sort: GallerySortOrder = GallerySortOrder.DATE,

    /**
     * The query the visible results belong to.
     *
     * Distinct from [query] because results lag the text field by the debounce
     * interval. Naming it in the "no results" message avoids claiming nothing
     * matched a query that has not been searched yet.
     */
    val activeQuery: String = "",
    val activeSort: GallerySortOrder = GallerySortOrder.DATE,

    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val galleries: List<Gallery> = emptyList(),

    /** True before the first results arrive for a query. */
    val isLoading: Boolean = false,
    /** True while jumping to a page, so the grid keeps the old list visible. */
    val isPageLoading: Boolean = false,
    val error: ApiException? = null,

    /** True once a query has been run, successfully or not. */
    val hasSearched: Boolean = false,
) {
    /** True when the current text cannot be understood; results are not fetched. */
    val hasSyntaxError: Boolean get() = !parsed.isValid

    /** The query is empty, so there is nothing to show but the syntax hints. */
    val isEmptyQuery: Boolean get() = query.isBlank()

    /** A query is valid and has results to page through. */
    val canGoFirst: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoPrevious: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoNext: Boolean get() = currentPage < totalPages && !isPageLoading
    val canGoLast: Boolean get() = currentPage < totalPages && !isPageLoading

    val showEmptyResults: Boolean
        get() = hasSearched && !isLoading && !isPageLoading &&
            error == null && galleries.isEmpty() && !hasSyntaxError && !isEmptyQuery
}
