package com.example.nhentai.ui.feature.settings.account

import com.example.nhentai.domain.model.AuthSession
import com.example.nhentai.domain.model.AuthState
import com.example.nhentai.domain.model.CurrentUser

/**
 * State of the account section inside Settings.
 *
 * Split from [AuthState] because the two answer different questions: [AuthState]
 * is "who is signed in", this is "what is the account screen doing". Keeping them
 * apart means a slow session-list load does not disturb the sign-in state, and a
 * sign-out does not blank the screen while it is still rendering.
 */
data class AuthUiState(
    /** The underlying sign-in state, rendered directly. */
    val authState: AuthState = AuthState.Unknown,
    /** Which sub-screen the account section is showing, if any. */
    val screen: AccountScreen = AccountScreen.Overview,
    /** True while a blocking operation (sign-in, sign-out, create key) runs. */
    val isBusy: Boolean = false,
    /** Message for the current failure, cleared once shown. */
    val error: String? = null,
) {
    val user: CurrentUser? get() = (authState as? AuthState.SignedIn)?.user
    val isSignedIn: Boolean get() = authState is AuthState.SignedIn
}

/** The sub-screens reachable from the account overview. */
sealed interface AccountScreen {

    /** Signed-out prompt or signed-in summary. */
    data object Overview : AccountScreen

    /** Username/email and password entry. */
    data object SignIn : AccountScreen

    /** Account creation. */
    data object Register : AccountScreen

    /** Devices currently signed in. */
    data object Sessions : AccountScreen

    /** API keys belonging to the account. */
    data object ApiKeys : AccountScreen
}

/** State for the session list, kept separate so it loads lazily. */
data class SessionsUiState(
    val isLoading: Boolean = true,
    val sessions: List<AuthSession> = emptyList(),
    val error: String? = null,
)

/** State for the API key list. */
data class ApiKeysUiState(
    val isLoading: Boolean = true,
    val keys: List<com.example.nhentai.domain.model.ApiKeyInfo> = emptyList(),
    /**
     * A key whose secret is still on screen.
     *
     * Non-null only immediately after creation: the server never returns the
     * secret again, so once this is dismissed the key can no longer be seen.
     */
    val newlyCreated: com.example.nhentai.domain.model.NewApiKey? = null,
    val error: String? = null,
)
