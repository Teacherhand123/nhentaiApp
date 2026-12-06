package com.example.nhentai.ui.feature.search

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.FeedFilter
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.domain.search.ParsedQuery
import com.example.nhentai.domain.search.SearchQueryParser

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
     * The query the visible results belong to -- **not** the raw text.
     *
     * This is what was actually sent, so the filter panel's conditions are already
     * folded in when there are any. Use [activeTypedQuery] to compare against the
     * text field.
     *
     * Naming it in the "no results" message shows the real query *and* explains
     * where the extra terms came from.
     */
    val activeQuery: String = "",
    /**
     * What the text field held when the visible results were requested.
     *
     * Kept separately from [activeQuery] because the two differ whenever the
     * filter panel contributes a term. The field, [isEditing] and the reset-on-new-
     * results effect all compare against *this*: comparing a typed string to a
     * merged one would report "still editing" forever, and the query control would
     * never collapse back to its button.
     */
    val activeTypedQuery: String = "",
    val activeSort: GallerySortOrder = GallerySortOrder.DATE,

    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val galleries: List<Gallery> = emptyList(),

    /** True before the first results arrive for a query. */
    val isLoading: Boolean = false,
    /**
     * True while jumping to a page.
     *
     * Drives the skeleton, exactly as [isLoading] does for a fresh query. The grid
     * is about to show different results, so the old cards must not stay tappable
     * while the request is in flight. [galleries] is replaced only when the new page
     * arrives.
     */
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

    /**
     * The conditions the feed is currently narrowed by, inherited from Home.
     *
     * Owned by [com.example.nhentai.data.preferences.FeedFilterPreferences] and
     * mirrored here, not a copy the screen may edit and write back: the search
     * screen inherits the feed's filter and must not change it. Editing the funnel
     * here narrows *this search only*, and leaving the screen discards it.
     *
     * Read from here rather than passed in through the route so a filter changed on
     * Home is already in force -- the two screens would otherwise disagree for as
     * long as someone forgot to thread a parameter through.
     */
    val inheritedFilter: FeedFilter = FeedFilter(),

    /**
     * The conditions this search is running under.
     *
     * Starts equal to [inheritedFilter] and moves away from it only when the user
     * edits the funnel on this screen. Always the panel's input and the sort's
     * source, whether or not [showFilter] is on -- the setting decides whether the
     * inherited terms are *applied*, and that is handled in `load`, not by hiding
     * state.
     */
    val filter: FeedFilter = FeedFilter(),

    /**
     * True once the funnel has been edited on this screen.
     *
     * Stops [inheritedFilter] from overwriting that edit when the feed's filter
     * changes underneath -- which it can, since both screens are alive in the same
     * process. Without it, a filter change on Home would reach in and replace a
     * panel the user had just set for this search, and the results would change
     * with no visible cause.
     */
    val filterEditedHere: Boolean = false,

    /**
     * Whether a search inherits and applies the home feed's filter.
     *
     * From Settings, on by default. Controls both whether the funnel button is
     * shown on this screen and whether [filter] (including its sort) is applied in
     * `load`; when off, searches fall back to the typed query and [sort] chips.
     */
    val showFilter: Boolean = true,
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
    val isEditing: Boolean get() = query.trim() != activeTypedQuery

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

    val showEmptyResults: Boolean
        get() = hasSearched && !isLoading && !isPageLoading &&
            error == null && galleries.isEmpty() && !hasSyntaxError && !isEmptyQuery

    companion object {
        /**
         * The state a screen opened on [query] starts in.
         *
         * A route that carries a query is not a visitor arriving at an empty search
         * screen -- it is a search already asked for, by a tag tap or by the dialog on
         * Home. Composing the default state for it drew one frame of "nothing typed
         * yet": an empty full-width field, the syntax help where the results were
         * about to be, and a header that had to shrink back a moment later.
         *
         * So the text is seeded in all three slots at once -- [query] for the field,
         * [activeTypedQuery] so the screen does not report itself as still being
         * edited, and [activeQuery] so the grid does not fall into its empty-query
         * branch -- and the flags say "a request is on its way" rather than "nothing
         * has been asked". [hasSearched] stays false: nothing has come back yet.
         *
         * A blank query returns the plain defaults, which is what a screen opened
         * without a route argument wants.
         */
        fun seededFrom(query: String): SearchUiState {
            if (query.isBlank()) return SearchUiState()

            return SearchUiState(
                query = query,
                // Parsed here as well: the field colours its tokens from this on the
                // very first frame, and an empty token list would draw a plain
                // sentence that recoloured itself a moment later. A malformed query
                // parses into its complaint, which is what the screen wants to show
                // anyway.
                parsed = SearchQueryParser.parse(query),
                activeQuery = query,
                activeTypedQuery = query,
                isLoading = true,
            )
        }
    }
}
