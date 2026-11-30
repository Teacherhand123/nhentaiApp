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
            .onEach { state ->
                _uiState.update { it.copy(authState = state) }
                // Losing the session makes the sub-screens meaningless.
                if (state !is com.example.nhentai.domain.model.AuthState.SignedIn) {
                    _uiState.update { current ->
                        if (current.screen == AccountScreen.Sessions) {
                            current.copy(screen = AccountScreen.Overview)
                        } else {
                            current
                        }
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    // region navigation

    fun openScreen(screen: AccountScreen) {
        _uiState.update { it.copy(screen = screen, error = null) }
        when (screen) {
            AccountScreen.Sessions -> loadSessions()
            AccountScreen.ApiKeys -> loadApiKeys()
            else -> Unit
        }
    }

    /**
     * Which captcha provider to render and the key to use.
     *
     * Fetched on demand rather than at startup: only the sign-in and registration
     * screens need it, and it is one fewer request on the paths that do not.
     */
    suspend fun captchaSiteKey(): Result<String> = authRepository.getCaptchaSiteKey()

    fun backToOverview() {
        _uiState.update { it.copy(screen = AccountScreen.Overview, error = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    // endregion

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
                    screen = if (result.isSuccess) AccountScreen.Overview else state.screen,
                )
            }

            if (result.isSuccess) {
                _effects.send(AccountEffect.Message("Signed in"))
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
                    screen = if (result.isSuccess) AccountScreen.Overview else state.screen,
                )
            }

            if (result.isSuccess) {
                _effects.send(AccountEffect.Message("Account created"))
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
            _uiState.update { it.copy(isBusy = false, screen = AccountScreen.Overview) }
            _effects.send(AccountEffect.Message("Signed out"))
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
                    screen = AccountScreen.Overview,
                    error = result.exceptionOrNull()?.toAccountMessage(),
                )
            }
            if (result.isSuccess) {
                _effects.send(AccountEffect.Message("Signed out on all devices"))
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

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            val result = authRepository.revokeSession(sessionId)
            if (result.isSuccess) {
                // Reload rather than removing locally: the server is the authority
                // on which sessions remain.
                loadSessions()
                _effects.send(AccountEffect.Message("Device signed out"))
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
                _effects.send(AccountEffect.Message("Key revoked"))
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
    private fun Throwable.toAccountMessage(): String = when (this) {
        is ApiException.RateLimited -> {
            val seconds = retryAfterSeconds
            if (seconds != null) "Too many attempts. Try again in ${seconds}s." else
                "Too many attempts. Try again shortly."
        }
        is ApiException.Unauthorized, is ApiException.BadRequest ->
            "Sign-in failed. Check your details and the verification, then try again."
        is ApiException.Network -> "No connection. Check your network and retry."
        is ApiException.Server -> "The server had a problem. Try again shortly."
        else -> message ?: "Something went wrong."
    }

    // endregion
}

/** One-shot events that must not replay on recomposition. */
sealed interface AccountEffect {
    data class Message(val message: String) : AccountEffect
}
