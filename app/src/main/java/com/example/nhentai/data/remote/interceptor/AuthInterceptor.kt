package com.example.nhentai.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the mandatory headers to every request and supplies the credential.
 *
 * `User-Agent` is required by the nhentai API documentation and is what they use
 * to identify traffic -- a missing or generic agent risks being throttled.
 *
 * # Why there is only one credential
 *
 * The app used to also carry an API key compiled into `BuildConfig`. That has been
 * removed: a key shipped inside the APK is readable by anyone who unzips it, and
 * it would spend *its owner's* rate-limit budget on a stranger's traffic. Since
 * every authenticated feature (favourites, blacklist, sessions, downloads) already
 * goes through a signed-in user's own token, the key added nothing except that
 * exposure.
 *
 * So a request is authenticated exactly when the user has signed in. Everything
 * else is anonymous, which the API supports for browsing.
 *
 * The prefix is nhentai's own and is not `Bearer`: it is `User <token>`.
 */
internal class AuthInterceptor(
    private val userAgent: String,
    /** Current access token, or null when signed out. */
    private val accessToken: () -> String?,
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

                accessToken()?.let { token ->
                    header("Authorization", "User $token")
                }
            }
            .build()

        return chain.proceed(request)
    }
}
