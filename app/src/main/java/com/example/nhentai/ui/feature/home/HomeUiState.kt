package com.example.nhentai.ui.feature.home

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.FeedFilter
import com.example.nhentai.domain.model.Gallery

/**
 * State of the home screen.
 *
 * Home is the full catalogue, narrowed by whatever the funnel is set to. With no
 * filter that is the newest-first listing; with one it is the equivalent search.
 * Either way it is still one list with one page bar, so the screen does not change
 * shape when a filter is applied.
 *
 * The feed is paginated explicitly rather than infinite: the API is offset-paged
 * over hundreds of thousands of galleries, so scrolling forever shifts the window
 * between requests and produces duplicates. Paging one page at a time keeps every
 * request addressable and every page stable.
 */
data class HomeUiState(
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val galleries: List<Gallery> = emptyList(),
    val isLoading: Boolean = true,
    /**
     * True while jumping to a page.
     *
     * Drives the skeleton, exactly as [isLoading] does for a first load: the grid
     * is about to show a different set of galleries, so the old cards must not stay
     * tappable while the request is in flight.
     *
     * [galleries] is still replaced only when the new page arrives -- clearing it
     * here would empty the list for the duration and leave nothing to keep the
     * scroll container from collapsing.
     */
    val isPageLoading: Boolean = false,
    /**
     * True while a pull-to-refresh is in flight.
     *
     * Separate from [isLoading] and [isPageLoading] because it is reported by a
     * different control: the refresh indicator the user is holding, not the page
     * bar or a centred spinner. Keeping the list on screen is part of the point --
     * a refresh should not blank the grid the user pulled on.
     */
    val isRefreshing: Boolean = false,
    val error: ApiException? = null,
    val configReady: Boolean = false,
    val configError: ApiException? = null,
    /** What the feed is currently filtered by. Persisted between launches. */
    val filter: FeedFilter = FeedFilter(),
    /**
     * False until the stored filter has been read.
     *
     * The first request must not be issued before this, or the feed loads
     * unfiltered and then immediately reloads -- two requests and a visible flash.
     */
    val isFilterLoaded: Boolean = false,
) {
    val canGoPrevious: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoNext: Boolean get() = currentPage < totalPages && !isPageLoading
    val canGoFirst: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoLast: Boolean get() = currentPage < totalPages && !isPageLoading

    val isEmpty: Boolean
        get() = !isLoading && !isPageLoading && error == null && galleries.isEmpty()

    /** True when the funnel has anything set, so the button can show a badge. */
    val hasActiveFilter: Boolean get() = !filter.isDefault

    /** Human-readable page indicator, e.g. "12 / 6645". */
    val pageLabel: String
        get() = "$currentPage / $totalPages"
}

/** One-shot effects, kept out of the state object. */
sealed interface HomeEffect {
    data class ShowMessage(val message: HomeMessage) : HomeEffect
}

/**
 * The failure notices the feed reports in a snackbar.
 *
 * Cases rather than finished sentences: the wording is a resource, and the view
 * model has no context to resolve one with -- nor should a message be frozen in
 * whatever language happened to be selected when the request failed.
 */
enum class HomeMessage {
    RateLimited,
    NoConnection,
    PageMissing,

    /** The failure is already explained on screen, so the notice is generic. */
    Generic,
}
