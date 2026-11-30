package com.example.nhentai.domain.model

/**
 * Whether the app is acting as a signed-in account, and if not, why.
 *
 * Distinct from a simple `User?` because "still checking" and "the token was
 * rejected" lead to different UI: the first shows a spinner, the second shows a
 * sign-in prompt rather than silently pretending nothing is wrong.
 */
sealed interface AuthState {

    /** Startup, before the stored token has been validated. */
    data object Unknown : AuthState

    /** No usable credential. */
    data object SignedOut : AuthState

    /**
     * A credential exists but the server rejected it, usually because the refresh
     * token expired or was revoked elsewhere.
     *
     * Separate from [SignedOut] so the UI can say "your session ended" instead of
     * showing a first-run sign-in prompt.
     */
    data object Expired : AuthState

    data class SignedIn(val user: CurrentUser) : AuthState
}

/** One signed-in device, from `GET /api/v2/auth/sessions`. */
data class AuthSession(
    val id: String,
    /** Epoch seconds. */
    val createdAt: Long,
    val expiresAt: Long,
    val ipAddress: String?,
    val userAgent: String?,
    /** True for the device making the request. */
    val current: Boolean,
)

/**
 * A stored API key.
 *
 * [keyPrefix] is the only part of the secret the server will show again, so this
 * type can never surface a full key.
 */
data class ApiKeyInfo(
    val id: String,
    val keyPrefix: String,
    val name: String,
    val createdAt: Long,
    val lastUsedAt: Long?,
)

/**
 * A freshly created API key.
 *
 * [key] is the full secret and exists only in this value: it is shown once and
 * then cannot be recovered, so the UI must present it before it is discarded.
 */
data class NewApiKey(
    val id: String,
    val key: String,
    val name: String,
)
