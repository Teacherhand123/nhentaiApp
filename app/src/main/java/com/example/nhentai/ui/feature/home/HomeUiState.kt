package com.example.nhentai.ui.feature.home

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery

/**
 * State of the home screen.
 *
 * Home is the latest feed, full stop. The Latest/Popular switch that used to sit
 * in the top pill is gone -- the pill is now the entry point to search, which is
 * what someone reaching for the top of the screen actually wants. Popular is
 * still reachable as a sort option inside search.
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
    /** True while jumping to a page, so the grid can keep the old list visible. */
    val isPageLoading: Boolean = false,
    val error: ApiException? = null,
    val configReady: Boolean = false,
    val configError: ApiException? = null,
) {
    val canGoPrevious: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoNext: Boolean get() = currentPage < totalPages && !isPageLoading
    val canGoFirst: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoLast: Boolean get() = currentPage < totalPages && !isPageLoading

    val isEmpty: Boolean
        get() = !isLoading && !isPageLoading && error == null && galleries.isEmpty()

    /** Human-readable page indicator, e.g. "12 / 6645". */
    val pageLabel: String
        get() = "$currentPage / $totalPages"
}

/** One-shot effects, kept out of the state object. */
sealed interface HomeEffect {
    data class ShowMessage(val message: String) : HomeEffect
}
