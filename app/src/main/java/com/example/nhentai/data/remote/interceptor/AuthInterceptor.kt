package com.example.nhentai.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the mandatory headers to every request and supplies the credential.
 *
 * `User-Agent` is required by the nhentai API documentation and is what they use
 * to identify traffic — a missing or generic agent risks being throttled.
 *
 * # Which credential
 *
 * Two schemes exist and only one may be sent. A signed-in user's token wins over
 * the build's API key: the token is what the person actually authenticated with,
 * it carries their own permissions and blacklist, and it is what the session
 * endpoints require. The API key is a fallback for builds that ship one, or for
 * users who have not signed in.
 *
 * Both use nhentai's non-standard `Authorization` prefix -- `User <token>` or
 * `Key <api_key>`, not `Bearer`.
 */
internal class AuthInterceptor(
    private val userAgent: String,
    private val apiKey: String,
    /** Current access token, or null when signed out. */
    // Defaulted rather than required so a caller that only needs the API-key path
    // (tests, and any future non-auth client) does not have to supply one.
    private val accessToken: () -> String? = { null },
    private val acceptLanguage: String = "en-US,en;q=0.9",
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()

        // The session endpoints identify the caller by refresh token instead, and
        // sending an Authorization header alongside it would be ambiguous.
        val isSessionEndpoint = original.url.encodedPath.contains("/auth/sessions")

        val request = original.newBuilder()
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .header("Accept-Language", acceptLanguage)
            .apply {
                if (isSessionEndpoint) return@apply

                val token = accessToken()
                when {
                    token != null -> header("Authorization", "User $token")
                    apiKey.isNotBlank() -> header("Authorization", "Key $apiKey")
                }
            }
            .build()

        return chain.proceed(request)
    }
}
