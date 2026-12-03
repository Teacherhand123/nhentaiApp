package com.example.nhentai.data.remote

import java.io.IOException

/**
 * Unified failure model for every API call.
 *
 * The v2 API signals problems in three ways the UI cares about differently:
 * - `429` — rate limited. `Retry-After` (seconds) is surfaced via [retryAfterSeconds]
 *   so the UI can offer "retry in Ns" instead of a bare failure.
 * - `401/403` — the user token is missing, expired or rejected, or a feature flag
 *   (e.g. `allow_downloads`) is off. The app ships no API key, so a recovered
 *   session -- a retry after refresh -- is the only thing that fixes these; see
 *   `TokenRefreshInterceptor`.
 * - `404` — the gallery/tag was removed or hidden.
 */
sealed class ApiException(
    override val message: String,
    override val cause: Throwable? = null,
) : IOException(message, cause) {

    /** Rate limited. [retryAfterSeconds] comes from the `Retry-After` header when present. */
    class RateLimited(
        val retryAfterSeconds: Long? = null,
        message: String = "Rate limited by nhentai",
    ) : ApiException(message)

    /** Missing or rejected credentials (401/403), or a disabled feature flag. */
    class Unauthorized(
        val code: Int,
        message: String,
    ) : ApiException(message)

    /** The requested resource does not exist (404). */
    class NotFound(message: String = "Not found") : ApiException(message)

    /** Server-side failure (5xx). */
    class Server(
        val code: Int,
        message: String,
    ) : ApiException(message)

    /** Malformed request (4xx other than the above), e.g. 422 validation errors. */
    class BadRequest(
        val code: Int,
        message: String,
    ) : ApiException(message)

    /** No connectivity, timeout, DNS failure, TLS error... */
    class Network(cause: Throwable) : ApiException(cause.message ?: "Network error", cause)

    /** The response body could not be deserialized. */
    class Serialization(cause: Throwable) : ApiException("Malformed response", cause)

    /** Anything else. */
    class Unknown(cause: Throwable? = null) : ApiException(cause?.message ?: "Unknown error", cause)

    /** True when retrying the same request later has a real chance of succeeding. */
    val isRetryable: Boolean
        get() = this is RateLimited || this is Network || this is Server
}
