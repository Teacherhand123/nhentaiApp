package com.example.nhentai.ui.feature.home

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery

/**
 * State of the home screen.
 *
 * The feed is paginated explicitly rather than infinite: the API is offset-paged
 * (66万 galleries / 6645 pages), so scrolling forever shifts the window between
 * requests and produces duplicates. Paging one page at a time keeps every request
 * addressable and every page stable.
 */
data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.LATEST,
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

/** Tabs on the home screen. */
enum class HomeTab(val label: String) {
    LATEST("Latest"),
    POPULAR("Popular"),
}

/** One-shot effects, kept out of the state object. */
sealed interface HomeEffect {
    data class ShowMessage(val message: String) : HomeEffect
}
