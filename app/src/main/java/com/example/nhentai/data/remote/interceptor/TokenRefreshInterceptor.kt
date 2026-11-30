package com.example.nhentai.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Refreshes an expired access token and replays the request once.
 *
 * Access tokens are short-lived. Without this, every screen would have to notice a
 * 401, arrange a refresh, and retry -- and several screens doing that at once
 * would each spend the refresh token, of which only the first would work.
 *
 * # Scope
 *
 * Only requests that actually carried a user token are retried. A 401 on a request
 * authenticated with the build's API key means that key is bad, and refreshing
 * would not help; a 401 on a request carrying nothing means the endpoint needs
 * auth, which the user can resolve by signing in.
 *
 * # Loop safety
 *
 * The refresh call itself must not re-enter this interceptor, or a server that
 * always answers 401 would produce an infinite chain. Two guards: the refresh
 * request goes to `/auth/refresh`, which is skipped by path, and each request is
 * marked after one retry so a still-failing access token gives up rather than
 * looping.
 */
internal class TokenRefreshInterceptor(
    /** True when the outgoing request will carry a user token. */
    private val hasUserToken: () -> Boolean,
    /** Performs the refresh and returns the new access token, or null on failure. */
    private val refresh: () -> String?,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        val response = chain.proceed(request)

        if (response.code != 401) return response
        if (!shouldAttemptRefresh(request.url.encodedPath)) return response
        // Already retried once with a fresh token: give up and let the caller see
        // the 401 rather than looping.
        if (request.header(RETRIED_HEADER) != null) return response
        if (!hasUserToken()) return response

        // The body must be released before the connection is reused.
        response.close()

        val newToken = try {
            refresh()
        } catch (e: IOException) {
            // Refresh failed at the network level; surface the original 401.
            return chain.proceed(request)
        } ?: return chain.proceed(request)

        val retried = request.newBuilder()
            .header("Authorization", "User $newToken")
            .header(RETRIED_HEADER, "1")
            .build()

        return chain.proceed(retried)
    }

    private fun shouldAttemptRefresh(path: String): Boolean = when {
        // Refreshing a refresh is how a loop starts.
        path.contains("/auth/refresh") -> false
        // Login failure means wrong credentials, not an expired token.
        path.contains("/auth/login") -> false
        path.contains("/auth/register") -> false
        else -> true
    }

    private companion object {
        const val RETRIED_HEADER = "X-Token-Retried"
    }
}
