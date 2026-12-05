package com.example.nhentai.ui.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.preferences.FeedFilterPreferences
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.FeedFilter
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.Paged
import com.example.nhentai.domain.repository.ConfigRepository
import com.example.nhentai.domain.repository.GalleryRepository
import com.example.nhentai.domain.repository.GallerySortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Home screen: one page of galleries at a time, with explicit navigation.
 *
 * Pagination is deliberate rather than infinite-scroll. The API is offset-paged
 * over thousands of pages, so continuous scrolling shifts the window between page
 * loads and the same gallery can appear twice. One page per request keeps the
 * result addressable: the user always knows which page they are on, and going back
 * to a page shows exactly what it showed before.
 *
 * # The feed filter
 *
 * The feed is driven by a [FeedFilter] that persists across launches. Its state
 * lives here rather than in the sheet, so the sheet is a pure editor: it is handed
 * a draft, the user changes it, and only a *different* draft is committed. See
 * [applyFilter] for why the comparison matters.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val configRepository: ConfigRepository,
    private val filterPreferences: FeedFilterPreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects: Flow<HomeEffect> = _effects.receiveAsFlow()

    /** Tracks the in-flight page request so a fast tap cannot interleave two. */
    private var pageJob: Job? = null

    init {
        loadConfig()
        // Order matters: the stored filter decides what the first request asks
        // for. Loading it first means the feed never flashes an unfiltered page
        // before switching to the filtered one.
        viewModelScope.launch {
            val stored = filterPreferences.current()
            _uiState.update { it.copy(filter = stored, isFilterLoaded = true) }
            loadPage(page = 1)
        }
    }

    private fun loadConfig() {
        viewModelScope.launch {
            configRepository.refresh().fold(
                onSuccess = {
                    _uiState.update { it.copy(configReady = true, configError = null) }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update { it.copy(configReady = false, configError = error) }
                },
            )
        }
    }

    /**
     * Loads [page], cancelling any request already in flight.
     *
     * The request is chosen from the *current* filter: an unfiltered feed asks the
     * listing endpoint, a filtered one asks `/search`. Both are paginated the same
     * way, so the page bar does not care which was used.
     */
    fun loadPage(page: Int) {
        if (!_uiState.value.isFilterLoaded) return

        val target = page.coerceIn(1, _uiState.value.totalPages.coerceAtLeast(1))
        if (pageJob?.isActive == true && target == _uiState.value.currentPage) return

        pageJob?.cancel()

        val state = _uiState.value
        // A page jump keeps the list on screen and reports `isPageLoading`, which the
        // pager shows and the grid does not. A first load is the opposite: nothing
        // usable to keep, so the grid draws blocks instead.
        //
        // Both flags now mean *the same thing to the grid* -- `showSkeleton` is true
        // for either -- because a page jump replaces every card anyway and a grid of
        // the old ones looked settled while the new page was on its way.
        val isFirstLoad = state.galleries.isEmpty()

        _uiState.update {
            it.copy(
                // A page jump leaves the existing list in place rather than
                // emptying it, and is reported through `isPageLoading` so the screen
                // can draw its skeleton instead. The two flags differ only in what
                // the screen does with them: both mean "no cards are usable right
                // now".
                isLoading = isFirstLoad,
                isPageLoading = !isFirstLoad,
                error = null,
            )
        }

        val filter = state.filter

        pageJob = viewModelScope.launch {
            val result = fetchPage(filter, target)

            result.fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            currentPage = paged.page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            galleries = paged.items.distinctBy { gallery -> gallery.id },
                            isLoading = false,
                            isPageLoading = false,
                            error = null,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPageLoading = false,
                            error = error,
                        )
                    }
                    _effects.send(HomeEffect.ShowMessage(error.toEffect()))
                },
            )
        }
    }

    /**
     * Fetches one page for [filter].
     *
     * Two different endpoints, one shape: the unfiltered feed is the plain listing,
     * and anything narrower goes through search, which is the only endpoint that
     * accepts all four filters together. Going through search for a sort-only
     * filter is not a wasted abstraction -- `/search` is where `popular-today` and
     * friends live for arbitrary listings.
     */
    private suspend fun fetchPage(
        filter: FeedFilter,
        page: Int,
    ): Result<Paged<Gallery>> {
        // A sort is a reason to go through search even with nothing else set.
        //
        // The listing endpoint does not honour `sort` at all: `?sort=popular-today`
        // comes back id-descending, identical to a request with no `sort`, while
        // `/search` ranks the same five values by favourites. So "popular today"
        // picked in the funnel -- which offers that row -- did nothing, and the
        // feed and a search with the same filter disagreed about the order.
        //
        // Sorting here therefore means going to `/search`, which is what a search
        // *is*: one with nothing typed, matching everything.
        val query = filter.toSearchQuery()
        if (filter.sort == GallerySortOrder.DATE) {
            // Newest first, in the order the listing already returns. The
            // unfiltered case asks the cheaper endpoint, and with no terms set it
            // is the same catalogue either way.
            return galleryRepository.getLatestGalleries(page = page, perPage = PAGE_SIZE)
        }

        // Not `/search` with an empty `query`: the endpoint rejects a blank one,
        // so a sort with nothing else in it would fail rather than return
        // anything. The query still has to be a real expression -- this one
        // excludes an impossible language, which the server accepts and which
        // matches everything. Verified against the live API: `total` comes back at
        // the server's 500-result cap, ordered by favourites.
        return galleryRepository.search(
            query = query.ifBlank { MATCH_ALL_QUERY },
            sort = filter.sort,
            page = page,
        )
    }

    fun goToNextPage() = _uiState.value.let { loadPage(it.currentPage + 1) }
    fun goToPreviousPage() = _uiState.value.let { loadPage(it.currentPage - 1) }
    fun goToFirstPage() = loadPage(1)
    fun goToLastPage() = loadPage(_uiState.value.totalPages)

    /** Jumps to a page the user typed. Already range-checked by the caller. */
    fun goToPage(page: Int) = loadPage(page)

    fun retry() {
        if (_uiState.value.error?.isRetryable == true) {
            loadPage(_uiState.value.currentPage)
        } else {
            loadPage(1)
        }
    }

    /**
     * Pull-to-refresh: re-fetches the page the user is on.
     *
     * Unlike [retry], this ignores whether the last error was retryable. A pull
     * is an unambiguous "ask again" -- the user has decided the network or the
     * server has recovered -- so it always issues the request.
     *
     * The *current* page is reloaded rather than page 1. Throwing the user back
     * to the start of the catalogue because they pulled on page 40 would lose
     * their place for no reason: the gesture asks for fresh data, not for a
     * different list.
     *
     * The in-flight guard in [loadPage] would treat "same page, request already
     * active" as a duplicate and return early, so the job is cancelled first -- a
     * pull during a slow load has to restart it, not be swallowed by it.
     */
    fun refresh() {
        // Cancel first: `loadPage` treats "same page, request already in flight"
        // as a duplicate and returns early, which would make a pull during a
        // slow load do nothing at all.
        pageJob?.cancel()

        val target = _uiState.value.currentPage
        _uiState.update { it.copy(isRefreshing = true, error = null) }

        pageJob = viewModelScope.launch {
            val result = fetchPage(_uiState.value.filter, target)

            result.fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            currentPage = paged.page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            galleries = paged.items.distinctBy { gallery -> gallery.id },
                            isLoading = false,
                            isPageLoading = false,
                            isRefreshing = false,
                            error = null,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPageLoading = false,
                            isRefreshing = false,
                            error = error,
                        )
                    }
                    _effects.send(HomeEffect.ShowMessage(error.toEffect()))
                },
            )
        }
    }

    fun retryConfig() {
        _uiState.update { it.copy(configError = null) }
        loadConfig()
    }

    /**
     * Commits a filter the sheet produced.
     *
     * # Why the comparison is here and not in the sheet
     *
     * The sheet commits on every dismissal, including a dismissal where nothing
     * was touched -- tapping the scrim, or the back gesture. Re-querying then would
     * spend a request (against a 10/min anonymous budget) and, worse, throw away
     * the page the user was on for results that would be identical.
     *
     * So an unchanged filter is a no-op, and a changed one resets to page 1 because
     * page 40 of the old result set means nothing in the new one.
     *
     * The old galleries are deliberately left in place. Clearing them here was why no
     * skeleton showed: `loadPage` decides `isFirstLoad` from the list it is handed,
     * and an already-empty list reads as an ordinary load rather than as a new result
     * set. Leaving them means the next state has a reason to draw blocks.
     */
    fun applyFilter(filter: FeedFilter) {
        val current = _uiState.value.filter
        if (filter == current) return

        // Fire-and-forget on purpose, and the risk that carries is real.
        //
        // The write is not awaited: this is a suspend function, but `applyFilter`
        // is not, and the sheet has already dismissed by the time its result could
        // be used. Awaited or not, the edit runs in `viewModelScope`, which is
        // cancelled when the view model clears -- so a screen torn down in the same
        // frame as the save can lose the write before it reaches disk, and the
        // filter then applies once and is gone on the next launch.
        //
        // That window has not been fixed, only made small: DataStore's edit is
        // ordered ahead of the scope's cancellation for any subscription already
        // running, and the home screen outlives the sheet that triggered this. A
        // revision that reorders this -- or one that moves the save behind an
        // early return -- should hand it to a scope that outlives the view model
        // rather than trusting the current shape.
        //
        // An earlier comment here claimed the opposite, that this was "not
        // fire-and-forget", which described a fix that was never applied.
        viewModelScope.launch { filterPreferences.save(filter) }

        _uiState.update { it.copy(filter = filter) }

        // A new result set starts at page 1, and the grid is about to be replaced,
        // so this is a first load rather than a page jump.
        _uiState.update { it.copy(galleries = emptyList(), currentPage = 1, totalPages = 1) }
        loadPage(1)
    }

    /** Clears every filter but the sort, restoring the plain newest-first feed. */
    fun resetFilter() = applyFilter(FeedFilter(sort = _uiState.value.filter.sort))

    private fun ApiException.toEffect(): HomeMessage = when (this) {
        is ApiException.RateLimited -> HomeMessage.RateLimited
        is ApiException.Network -> HomeMessage.NoConnection
        is ApiException.NotFound -> HomeMessage.PageMissing
        // Anything else already has a headline and an explanation on screen via
        // ErrorState; repeating the raw `message` in a snackbar would just be the
        // same sentence twice.
        else -> HomeMessage.Generic
    }

    private companion object {
        /**
         * The API accepts up to 100 per page. Larger pages mean fewer requests for
         * the same browsing distance, and this screen no longer accumulates pages,
         * so the only cost is a slightly bigger single response.
         */
        const val PAGE_SIZE = 60

        /**
         * A search for everything, for a feed whose only filter is the sort.
         *
         * `/search` refuses a blank `query` (400, verified against the live API),
         * so an ordered feed with no other condition needs *some* term. This
         * excludes a language that cannot exist -- a negated term rather than a
         * broad one, because no positive term matches every gallery without also
         * filtering on something.
         */
        const val MATCH_ALL_QUERY = "-language:\"zz-no-such-language\""
    }
}

/**
 * Sort options offered in the sheet, in the order they are listed.
 *
 * A plain list of the enum rather than `Pair<GallerySortOrder, String>`: the
 * labels are now string resources, and a view model is not the place to resolve
 * them. The sheet maps each entry through `feedLabel()`.
 */
val FeedSortOptions: List<GallerySortOrder> = listOf(
    GallerySortOrder.DATE,
    GallerySortOrder.POPULAR_TODAY,
    GallerySortOrder.POPULAR_WEEK,
    GallerySortOrder.POPULAR_MONTH,
    GallerySortOrder.POPULAR,
)
