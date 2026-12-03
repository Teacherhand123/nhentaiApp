package com.example.nhentai.ui.feature.settings.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
 * Drives the account section of Settings.
 *
 * The captcha token is *not* held here. It arrives from a composable that owns a
 * WebView, is valid for one use and a couple of minutes, and putting it in a
 * ViewModel would mean it survives configuration changes that should have
 * invalidated it. The screen passes it into [signIn] / [register] at the moment
 * the user submits.
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _sessions = MutableStateFlow(SessionsUiState())
    val sessions: StateFlow<SessionsUiState> = _sessions.asStateFlow()

    private val _apiKeys = MutableStateFlow(ApiKeysUiState())
    val apiKeys: StateFlow<ApiKeysUiState> = _apiKeys.asStateFlow()

    private val _effects = Channel<AccountEffect>(Channel.BUFFERED)
    val effects: Flow<AccountEffect> = _effects.receiveAsFlow()

    init {
        // Mirrors the repository's state into the UI state so a sign-out from
        // anywhere (including token expiry) updates this screen without polling.
        authRepository.authState
            .onEach { state -> _uiState.update { it.copy(authState = state) } }
            .launchIn(viewModelScope)
    }

    /**
     * Which captcha provider to render and the key to use.
     *
     * Fetched on demand rather than at startup: only the sign-in and registration
     * screens need it, and it is one fewer request on the paths that do not.
     */
    suspend fun captchaSiteKey(): Result<String> = authRepository.getCaptchaSiteKey()

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    /**
     * Signs in with a captcha token the screen obtained.
     *
     * On success the screen is returned to the overview, where it will now render
     * the signed-in summary.
     */
    fun signIn(username: String, password: String, captchaToken: String) {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }

            val result = authRepository.signIn(
                username = username.trim(),
                password = password,
                captchaToken = captchaToken,
            )

            _uiState.update { state ->
                state.copy(
                    isBusy = false,
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }

            if (result.isSuccess) {
                _effects.send(AccountEffect.Message(AccountMessage.SignedIn))
            }
        }
    }

    fun register(username: String, email: String, password: String, captchaToken: String) {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, error = null) }

            val result = authRepository.register(
                username = username.trim(),
                email = email.trim(),
                password = password,
                captchaToken = captchaToken,
            )

            _uiState.update { state ->
                state.copy(
                    isBusy = false,
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }

            if (result.isSuccess) {
                _effects.send(AccountEffect.Message(AccountMessage.Created))
            }
        }
    }

    fun signOut() {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            // The repository clears local state first, so the UI reflects the
            // sign-out even if the server call fails.
            authRepository.signOut()
            _uiState.update { it.copy(isBusy = false) }
            _effects.send(AccountEffect.Message(AccountMessage.SignedOut))
        }
    }

    fun signOutEverywhere() {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = authRepository.signOutEverywhere()
            _uiState.update {
                it.copy(
                    isBusy = false,
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }
            if (result.isSuccess) {
                _effects.send(AccountEffect.Message(AccountMessage.SignedOutEverywhere))
            }
        }
    }

    // region sessions

    fun loadSessions() {
        viewModelScope.launch {
            _sessions.update { it.copy(isLoading = true, error = null) }
            val result = authRepository.getSessions()
            _sessions.update { state ->
                state.copy(
                    isLoading = false,
                    sessions = result.getOrDefault(state.sessions),
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }
        }
    }

    /**
     * Signs one device out.
     *
     * Guarded against a second request for the same row: the button is replaced
     * by a spinner while this runs, but the row can still be tapped twice in the
     * frame before that recomposition lands, and a duplicate DELETE would spend
     * another request against the route's budget to be told the session is
     * already gone.
     */
    fun revokeSession(sessionId: String) {
        if (_sessions.value.revoking != null) return

        viewModelScope.launch {
            _sessions.update { it.copy(revoking = sessionId, error = null) }

            val result = authRepository.revokeSession(sessionId)

            // Cleared on both paths, and before the reload: a spinner left running
            // on a row that will never change again is the worst outcome here, and
            // an early return added later is one line away from doing exactly that.
            _sessions.update { it.copy(revoking = null) }

            if (result.isSuccess) {
                // Reload rather than removing locally: the server is the authority
                // on which sessions remain.
                loadSessions()
                _effects.send(AccountEffect.Message(AccountMessage.DeviceSignedOut))
            } else {
                _sessions.update {
                    it.copy(error = result.exceptionOrNull()?.toAccountMessage())
                }
            }
        }
    }

    // endregion

    // region api keys

    fun loadApiKeys() {
        viewModelScope.launch {
            _apiKeys.update { it.copy(isLoading = true, error = null) }
            val result = authRepository.getApiKeys()
            _apiKeys.update { state ->
                state.copy(
                    isLoading = false,
                    keys = result.getOrDefault(state.keys),
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }
        }
    }

    /**
     * Creates a key and keeps the secret in state so the UI can show it once.
     *
     * It is deliberately not sent through [AccountEffect]: an effect is a
     * one-shot event, and this value has to survive until the user dismisses the
     * dialog that displays it.
     */
    fun createApiKey(name: String) {
        if (name.isBlank()) return

        viewModelScope.launch {
            _apiKeys.update { it.copy(isLoading = true, error = null) }
            val result = authRepository.createApiKey(name.trim())
            result.fold(
                onSuccess = { created ->
                    _apiKeys.update { it.copy(isLoading = false, newlyCreated = created) }
                    loadApiKeys()
                },
                onFailure = { error ->
                    _apiKeys.update {
                        it.copy(isLoading = false, error = error.toAccountMessage())
                    }
                },
            )
        }
    }

    fun dismissCreatedKey() {
        _apiKeys.update { it.copy(newlyCreated = null) }
    }

    fun revokeApiKey(keyId: String) {
        viewModelScope.launch {
            val result = authRepository.revokeApiKey(keyId)
            if (result.isSuccess) {
                loadApiKeys()
                _effects.send(AccountEffect.Message(AccountMessage.KeyRevoked))
            } else {
                _apiKeys.update {
                    it.copy(error = result.exceptionOrNull()?.toAccountMessage())
                }
            }
        }
    }

    // endregion

    /**
     * Turns a failure into something worth showing.
     *
     * The auth endpoints answer with a uniform 400/401 so that a wrong password, a
     * spent captcha and a failed challenge are indistinguishable -- deliberately,
     * to frustrate credential stuffing. Rather than inventing a cause, the message
     * says what the user can act on.
     */
    private fun Throwable.toAccountMessage(): AccountError = when (this) {
        is ApiException.RateLimited -> {
            val seconds = retryAfterSeconds
            if (seconds != null) AccountError.TooManySeconds(seconds) else AccountError.TooMany
        }
        is ApiException.Unauthorized, is ApiException.BadRequest -> AccountError.SignInFailed
        is ApiException.Network -> AccountError.Network
        is ApiException.Server -> AccountError.Server
        else -> AccountError.Generic
    }

    // endregion
}

/**
 * What went wrong, before it has been phrased.
 *
 * Errors used to be produced here as finished strings, which cannot be translated:
 * a view model has no `Context`, and the message would be frozen in the language
 * that was current when the request failed. Naming the *case* instead lets the
 * screen render it through `stringResource`, in whatever language is selected by
 * the time it is drawn.
 */
sealed interface AccountError {
    data class TooManySeconds(val seconds: Long) : AccountError
    data object TooMany : AccountError
    data object SignInFailed : AccountError
    data object Network : AccountError
    data object Server : AccountError
    data object Generic : AccountError
}

/**
 * The outcomes that are reported as a snackbar.
 *
 * Same reasoning as [AccountError]: the view model says what happened, the screen
 * says it in the user's language.
 */
enum class AccountMessage {
    SignedIn,
    Created,
    SignedOut,
    SignedOutEverywhere,
    DeviceSignedOut,
    KeyRevoked,
}

/** One-shot events that must not replay on recomposition. */
sealed interface AccountEffect {
    data class Message(val message: AccountMessage) : AccountEffect
}
