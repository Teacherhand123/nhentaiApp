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
    /** True while a blocking operation (sign-in, sign-out, create key) runs. */
    val isBusy: Boolean = false,
    /**
     * The current failure, or null.
     *
     * A case rather than a sentence: translating it is the screen's job, so the
     * wording follows the selected language instead of the one that happened to
     * be active when the request failed.
     */
    val error: AccountError? = null,
) {
    val user: CurrentUser? get() = (authState as? AuthState.SignedIn)?.user
    val isSignedIn: Boolean get() = authState is AuthState.SignedIn
}

// The account sub-screens (sign-in, register, sessions, API keys) are navigation
// destinations in their own right -- see Destination.SettingsSignIn and friends.
// They used to be a `when` over an AccountScreen value held here, which meant the
// system back gesture left Settings entirely instead of unwinding one level. The
// enum went with the change; nothing reads a "which sub-screen" field any more.

/** State for the session list, kept separate so it loads lazily. */
data class SessionsUiState(
    val isLoading: Boolean = true,
    val sessions: List<AuthSession> = emptyList(),
    val error: AccountError? = null,
    /**
     * The session currently being revoked, or null.
     *
     * A single id rather than a set: the list only permits one revocation at a
     * time, and a set would suggest otherwise. It drives the spinner on exactly
     * that row -- a screen-wide [isLoading] would blank the list being looked at,
     * which is the wrong thing to hide while the user waits.
     */
    val revoking: String? = null,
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
    val error: AccountError? = null,
)
