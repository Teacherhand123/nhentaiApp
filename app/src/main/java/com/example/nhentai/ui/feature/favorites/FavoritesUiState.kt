package com.example.nhentai.ui.feature.favorites

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery

/**
 * State of the favourites screen.
 *
 * Paged explicitly, like Home: `/favorites` is offset-paged, so an endless list
 * would shift its window between requests and show duplicates.
 */
data class FavoritesUiState(
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val galleries: List<Gallery> = emptyList(),
    val isLoading: Boolean = true,
    /** True while jumping to a page, so the grid keeps the old list visible. */
    val isPageLoading: Boolean = false,
    /**
     * True while a pull-to-refresh is in flight.
     *
     * Reported by the refresh indicator rather than by the grid or the page bar,
     * and the list stays on screen throughout -- a refresh should not blank the
     * grid the user pulled on.
     */
    val isRefreshing: Boolean = false,
    val error: ApiException? = null,
    /**
     * Whether the user is signed in.
     *
     * Favourites are per-account and the endpoint requires authentication, so a
     * signed-out user needs a prompt rather than an empty grid that looks like
     * they simply have no favourites.
     */
    val isSignedIn: Boolean = false,
    /** Ids whose favourite toggle is in flight, so their buttons can show progress. */
    val updatingIds: Set<Long> = emptySet(),
) {
    val canGoFirst: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoPrevious: Boolean get() = currentPage > 1 && !isPageLoading
    val canGoNext: Boolean get() = currentPage < totalPages && !isPageLoading
    val canGoLast: Boolean get() = currentPage < totalPages && !isPageLoading

    /** Nothing to show because the account has no favourites. */
    val isEmpty: Boolean
        get() = isSignedIn && !isLoading && !isPageLoading && error == null &&
            galleries.isEmpty()
}

/** One-shot effects. */
sealed interface FavoritesEffect {
    data class ShowMessage(val message: FavoritesMessage) : FavoritesEffect
}

/**
 * The failure notices this screen reports.
 *
 * Cases rather than sentences, so the wording follows the selected language and
 * the view model stays free of `Context`. [RateLimited] carries the server's
 * `Retry-After`; the rest are self-describing.
 */
sealed interface FavoritesMessage {
    data class RateLimited(val seconds: Long) : FavoritesMessage
    data object SessionEnded : FavoritesMessage
    data object Network : FavoritesMessage
    data object Server : FavoritesMessage

    /** A failure with nothing specific this screen can say about it. */
    data object Generic : FavoritesMessage
}
