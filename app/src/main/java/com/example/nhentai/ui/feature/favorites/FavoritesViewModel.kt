package com.example.nhentai.ui.feature.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.AuthState
import com.example.nhentai.domain.repository.AuthRepository
import com.example.nhentai.domain.repository.GalleryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Favourites screen.
 *
 * The list is per-account, so it follows the sign-in state: it loads when there is
 * an account, clears when there is not, and reloads when the account changes. That
 * last part matters -- signing out and back in as someone else must not leave the
 * previous account's favourites on screen.
 */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    private val _effects = Channel<FavoritesEffect>(Channel.BUFFERED)
    val effects: Flow<FavoritesEffect> = _effects.receiveAsFlow()

    /** Tracks the in-flight page request so a fast tap cannot interleave two. */
    private var pageJob: Job? = null

    /** The account the current list belongs to, so a change can be detected. */
    private var loadedForUserId: Long? = null

    init {
        authRepository.authState
            .onEach { state ->
                val signedIn = state is AuthState.SignedIn
                val userId = (state as? AuthState.SignedIn)?.user?.id

                _uiState.update { it.copy(isSignedIn = signedIn) }

                when {
                    // Signed out: drop the list. Keeping it would show one account's
                    // favourites to whoever is at the device next.
                    !signedIn -> {
                        pageJob?.cancel()
                        loadedForUserId = null
                        _uiState.update {
                            it.copy(
                                galleries = emptyList(),
                                currentPage = 1,
                                totalPages = 1,
                                isLoading = false,
                                isPageLoading = false,
                                error = null,
                                query = "",
                            )
                        }
                    }

                    // Signed in, or a different account than the loaded one.
                    userId != loadedForUserId -> {
                        loadedForUserId = userId
                        // A query belongs to the account it was typed against: a
                        // different account opening on the previous one's filter
                        // would look like it had happened to lose most of its
                        // favourites.
                        _uiState.update { it.copy(query = "") }
                        loadPage(1)
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    /** Loads [page], cancelling any request already in flight. */
    fun loadPage(page: Int) {
        if (!_uiState.value.isSignedIn) return

        val target = page.coerceIn(1, _uiState.value.totalPages.coerceAtLeast(1))
        if (pageJob?.isActive == true && target == _uiState.value.currentPage) return

        pageJob?.cancel()

        val isFirstLoad = _uiState.value.galleries.isEmpty()
        _uiState.update {
            it.copy(
                // A page jump leaves the existing list in place rather than
                // emptying it, and is reported through `isPageLoading` so the screen
                // can draw its skeleton instead. Both flags mean "no cards are
                // usable right now" as far as the screen is concerned.
                isLoading = isFirstLoad,
                isPageLoading = !isFirstLoad,
                error = null,
            )
        }

        val query = _uiState.value.query.ifBlank { null }

        pageJob = viewModelScope.launch {
            galleryRepository.getFavorites(query = query, page = target).fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            currentPage = paged.page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            // Everything on this screen is a favourite by
                            // definition; the list payload carries no flag.
                            galleries = paged.items
                                .distinctBy { gallery -> gallery.id }
                                .map { gallery -> gallery.copy(isFavorited = true) },
                            isLoading = false,
                            isPageLoading = false,
                            error = null,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update {
                        it.copy(isLoading = false, isPageLoading = false, error = error)
                    }
                    _effects.send(FavoritesEffect.ShowMessage(error.toMessage()))
                },
            )
        }
    }

    fun goToNextPage() = _uiState.value.let { loadPage(it.currentPage + 1) }
    fun goToPreviousPage() = _uiState.value.let { loadPage(it.currentPage - 1) }
    fun goToFirstPage() = loadPage(1)
    fun goToLastPage() = loadPage(_uiState.value.totalPages)

    /** Jumps to a page the user typed. Already range-checked by the caller. */
    fun goToPage(page: Int) = loadPage(page)

    fun retry() {
        loadPage(_uiState.value.currentPage)
    }

    /**
     * Pull-to-refresh: re-fetches the current page.
     *
     * The current page rather than the first, for the same reason as Home: the
     * gesture asks for fresh data, not for a different list, and dropping the user
     * back to page 1 would lose their place for nothing.
     *
     * [loadPage] refuses a request for the page already showing while one is in
     * flight, so the job is cancelled first -- otherwise a pull during a slow load
     * would be swallowed as a duplicate.
     */
    fun refresh() {
        if (!_uiState.value.isSignedIn) return

        pageJob?.cancel()
        val target = _uiState.value.currentPage
        val query = _uiState.value.query.ifBlank { null }
        _uiState.update { it.copy(isRefreshing = true, error = null) }

        pageJob = viewModelScope.launch {
            galleryRepository.getFavorites(query = query, page = target).fold(
                onSuccess = { paged ->
                    _uiState.update {
                        it.copy(
                            currentPage = paged.page,
                            totalPages = paged.totalPages.coerceAtLeast(1),
                            galleries = paged.items
                                .distinctBy { gallery -> gallery.id }
                                .map { gallery -> gallery.copy(isFavorited = true) },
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
                    _effects.send(FavoritesEffect.ShowMessage(error.toMessage()))
                },
            )
        }
    }

    /**
     * Narrows the list to a query, or clears it when [query] is blank.
     *
     * Filtered on the server rather than over the page on screen. These favourites
     * arrive 25 at a time from an offset-paged endpoint, so a client-side filter
     * would only ever search the page in view: something saved last year would be
     * reported as not matching while it sat on page 7.
     *
     * Always a jump back to page 1. A query asks a new question, and page 4 of the
     * previous answer is not page 4 of this one -- keeping the page number would
     * land the user past the end of a shorter result set and show an empty grid
     * for a search that did match.
     */
    fun setQuery(query: String) {
        if (!_uiState.value.isSignedIn) return

        val trimmed = query.trim()
        if (trimmed == _uiState.value.query) return

        pageJob?.cancel()
        _uiState.update { it.copy(query = trimmed) }
        loadPage(1)
    }

    /**
     * Flips a gallery's favourite state.
     *
     * The card is **not** removed from the list. Tapping the heart here is as easy
     * to do by accident as it is anywhere else, and a card that disappears the
     * moment it is tapped gives the user nothing to tap again -- the undo costs a
     * trip to the gallery and back. Leaving it in place with an outlined heart
     * makes the action reversible with one more tap, which is what a toggle should
     * be.
     *
     * The list is stale until the next refresh: a gallery whose heart is now empty
     * is no longer a favourite. That is the same trade a checklist makes, and it is
     * preferable to yanking the row out from under the finger.
     *
     * Pessimistic: the heart shows a spinner and does not change until the server
     * confirms, so the icon never claims something that is not yet true.
     */
    fun toggleFavorite(galleryId: Long) {
        if (galleryId in _uiState.value.updatingIds) return
        val gallery = _uiState.value.galleries.firstOrNull { it.id == galleryId } ?: return

        val target = !gallery.isFavorited
        _uiState.update { it.copy(updatingIds = it.updatingIds + galleryId) }

        viewModelScope.launch {
            galleryRepository.setFavorite(galleryId, favorite = target).fold(
                onSuccess = { favorited ->
                    _uiState.update { state ->
                        state.copy(
                            galleries = state.galleries.map { item ->
                                if (item.id == galleryId) item.copy(isFavorited = favorited) else item
                            },
                            updatingIds = state.updatingIds - galleryId,
                        )
                    }
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update { it.copy(updatingIds = it.updatingIds - galleryId) }
                    _effects.send(FavoritesEffect.ShowMessage(error.toMessage()))
                },
            )
        }
    }
}

/**
 * Message for a failure, phrased for this screen.
 *
 * "Not authorised" needs explaining here: the only way removing a favourite fails
 * that way is that the session ended between loading the list and tapping it.
 */
private fun ApiException.toMessage(): FavoritesMessage = when (this) {
    is ApiException.RateLimited -> FavoritesMessage.RateLimited(retryAfterSeconds ?: 30L)
    is ApiException.Unauthorized -> FavoritesMessage.SessionEnded
    is ApiException.Network -> FavoritesMessage.Network
    is ApiException.Server -> FavoritesMessage.Server
    else -> FavoritesMessage.Generic
}
