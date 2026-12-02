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

    /**
     * Bumped every time a search is run.
     *
     * The screen watches this to know that a submit happened -- as opposed to the
     * field merely being edited -- and collapses the query control back to its
     * round button when the counter moves. A plain boolean would have to be reset,
     * and resetting it from the UI is the kind of two-way write that goes wrong the
     * moment two submits happen close together.
     */
    val submitCount: Int = 0,
) {
    /**
     * True while a query is in the field that has not been submitted yet.
     *
     * Searching is an explicit act, so the text and the results are allowed to
     * disagree: the user can type a new query and look at it for as long as they
     * like before pressing search. Everything this screen displays below the field
     * is decided from [activeQuery] rather than [query], and this is the flag that
     * says the two are currently different.
     */
    val isEditing: Boolean get() = query.trim() != activeQuery

    /** True when the current text cannot be understood; results are not fetched. */
    val hasSyntaxError: Boolean get() = !parsed.isValid

    /**
     * Nothing has been submitted yet, so there is nothing to show but the syntax
     * hints.
     *
     * Deliberately keyed on the *submitted* query rather than what is in the field:
     * typing a first query must not wipe the hints out from under the user's eyes
     * while they are still halfway through writing it. They describe how to write a
     * query, which is exactly what someone typing one needs to see.
     */
    val isEmptyQuery: Boolean get() = activeQuery.isBlank()

    /** A query is valid and has results to page through. */
    val canGoFirst: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoPrevious: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoNext: Boolean get() = currentPage < totalPages && !isPageLoading
    val canGoLast: Boolean get() = currentPage < totalPages && !isPageLoading

    val showEmptyResults: Boolean
        get() = hasSearched && !isLoading && !isPageLoading &&
            error == null && galleries.isEmpty() && !hasSyntaxError && !isEmptyQuery
}
