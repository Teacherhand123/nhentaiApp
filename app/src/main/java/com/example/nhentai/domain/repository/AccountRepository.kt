package com.example.nhentai.domain.repository

import com.example.nhentai.domain.model.CurrentUser
import kotlinx.coroutines.flow.StateFlow

/**
 * Identity of the caller.
 *
 * The app currently authenticates with the API key baked into BuildConfig, so
 * there is no interactive login yet — [currentUser] is populated by a single
 * `GET /user` call at startup and stays null when the key is missing or invalid.
 */
interface AccountRepository {

    /**
     * Cached account, or null before [refresh] succeeds.
     *
     * A null value means "no working credential": the UI hides actions that
     * require authentication instead of letting them fail with a 401.
     */
    val currentUser: StateFlow<CurrentUser?>

    /** True once [refresh] has run, regardless of outcome. */
    val checked: StateFlow<Boolean>

    /** Validates the credential via `GET /user` and updates [currentUser]. */
    suspend fun refresh(): Result<CurrentUser>

    /** Cheap synchronous check used by the UI to enable authenticated actions. */
    fun isSignedIn(): Boolean = currentUser.value != null
}
