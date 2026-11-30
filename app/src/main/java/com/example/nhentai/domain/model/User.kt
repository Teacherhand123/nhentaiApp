package com.example.nhentai.domain.model

/**
 * The signed-in account.
 *
 * Only populated when the request carries a valid credential; `email` is hidden
 * for API-key authentication by design.
 */
data class CurrentUser(
    val id: Long,
    val username: String,
    val slug: String,
    val avatarUrl: String,
) {
    companion object {
        /** Placeholder used when the credential could not be validated. */
        val Unknown = CurrentUser(
            id = -1,
            username = "Anonymous",
            slug = "anonymous",
            avatarUrl = "",
        )
    }
}
