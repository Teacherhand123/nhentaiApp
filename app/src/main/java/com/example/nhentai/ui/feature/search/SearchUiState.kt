package com.example.nhentai.ui.feature.search

import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.domain.search.ParsedQuery

/**
 * State of the search screen.
 *
 * The parsed query is kept alongside the raw text so the text field can render
 * colouring without re-parsing on every frame, and so the error hint does not
 * flicker while the user is mid-word.
 */
data class SearchUiState(
    /** Exactly what is in the text field. */
    val query: String = "",
    /** [query] after parsing; drives highlighting and validation. */
    val parsed: ParsedQuery = ParsedQuery(emptyList(), emptyList()),
    val sort: GallerySortOrder = GallerySortOrder.DATE,
    /**
     * The query the results correspond to.
     *
     * Distinct from [query] because results lag the text field by the debounce
     * interval; showing this in the "no results" message avoids claiming there
     * were no results for a query that has not been searched yet.
     */
    val activeQuery: String = "",
    /** True once the user has submitted something worth searching for. */
    val hasSearched: Boolean = false,
) {
    /** Suggestions offered while typing a namespace. */
    val completions: List<String> get() = emptyList()

    /** True when the current text cannot be understood; results are not fetched. */
    val hasSyntaxError: Boolean get() = !parsed.isValid

    /** The query is empty, so there is nothing to show but the syntax hints. */
    val isEmptyQuery: Boolean get() = query.isBlank()
}
