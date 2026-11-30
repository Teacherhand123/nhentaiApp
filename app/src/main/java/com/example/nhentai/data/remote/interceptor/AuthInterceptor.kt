package com.example.nhentai.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the mandatory headers to every request.
 *
 * `User-Agent` is required by the nhentai API documentation and is what they
 * use to identify traffic — a missing or generic agent risks being throttled.
 *
 * `Authorization` uses nhentai's non-standard `Key <token>` scheme (not
 * `Bearer`). Supplying it turns anonymous limits into authenticated ones and
 * enables personalisation (blacklist filtering, `is_favorited`, ...).
 */
internal class AuthInterceptor(
    private val userAgent: String,
    private val apiKey: String,
    private val acceptLanguage: String = "en-US,en;q=0.9",
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .header("Accept-Language", acceptLanguage)
            .apply {
                if (apiKey.isNotBlank()) {
                    header("Authorization", "Key $apiKey")
                }
            }
            .build()

        return chain.proceed(request)
    }
}
