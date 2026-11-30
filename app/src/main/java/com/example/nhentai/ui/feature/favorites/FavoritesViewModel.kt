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
                            )
                        }
                    }

                    // Signed in, or a different account than the loaded one.
                    userId != loadedForUserId -> {
                        loadedForUserId = userId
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
                // A page jump keeps the grid on screen so the layout does not
                // collapse into a spinner while the request is in flight.
                isLoading = isFirstLoad,
                isPageLoading = !isFirstLoad,
                error = null,
            )
        }

        pageJob = viewModelScope.launch {
            galleryRepository.getFavorites(page = target).fold(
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
                        it.copy(isLoading = false, isPageLoading = false, error = error)
                    }
                    _effects.send(FavoritesEffect.ShowMessage(error.userMessage()))
                },
            )
        }
    }

    fun goToNextPage() = _uiState.value.let { loadPage(it.currentPage + 1) }
    fun goToPreviousPage() = _uiState.value.let { loadPage(it.currentPage - 1) }
    fun goToFirstPage() = loadPage(1)
    fun goToLastPage() = loadPage(_uiState.value.totalPages)

    fun retry() {
        loadPage(_uiState.value.currentPage)
    }

    /**
     * Removes a gallery from favourites.
     *
     * Optimistic: the card disappears immediately and comes back if the server
     * disagrees. Removing it from *this* list is the whole action, so making the
     * user wait a round trip before it happens would feel broken.
     *
     * On failure the gallery is re-inserted at its original index rather than at
     * the end, so the list does not silently reorder.
     */
    fun removeFavorite(galleryId: Long) {
        if (galleryId in _uiState.value.updatingIds) return

        val before = _uiState.value.galleries
        val index = before.indexOfFirst { it.id == galleryId }
        if (index == -1) return

        _uiState.update {
            it.copy(
                galleries = before.filterNot { gallery -> gallery.id == galleryId },
                updatingIds = it.updatingIds + galleryId,
            )
        }

        viewModelScope.launch {
            galleryRepository.setFavorite(galleryId, favorite = false).fold(
                onSuccess = {
                    _uiState.update { it.copy(updatingIds = it.updatingIds - galleryId) }
                    _effects.send(FavoritesEffect.ShowMessage("Removed from favorites"))
                },
                onFailure = { throwable ->
                    val error = throwable as? ApiException ?: ApiException.Unknown(throwable)
                    _uiState.update { state ->
                        val restored = state.galleries.toMutableList().apply {
                            add(index.coerceIn(0, size), before[index])
                        }
                        state.copy(
                            galleries = restored,
                            updatingIds = state.updatingIds - galleryId,
                        )
                    }
                    _effects.send(FavoritesEffect.ShowMessage(error.userMessage()))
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
internal fun ApiException.userMessage(): String = when (this) {
    is ApiException.RateLimited -> "Too many requests. Try again in ${retryAfterSeconds ?: 30}s."
    is ApiException.Unauthorized -> "Your session ended. Sign in again from Settings."
    is ApiException.Network -> "No connection. Check your network and retry."
    is ApiException.Server -> "The server had a problem. Try again shortly."
    else -> message
}
