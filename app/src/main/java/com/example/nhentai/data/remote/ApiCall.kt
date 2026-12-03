package com.example.nhentai.data.remote

import kotlinx.coroutines.CancellationException
import okhttp3.ResponseBody
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Runs a Retrofit call and folds every failure mode into [ApiException].
 *
 * Repositories use this so callers only ever deal with `Result<T>`.
 */
internal suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    // Never swallow cancellation — it must propagate to the calling scope.
    throw e
} catch (e: HttpException) {
    Result.failure(e.toApiException())
} catch (e: SocketTimeoutException) {
    Result.failure(ApiException.Network(e))
} catch (e: UnknownHostException) {
    Result.failure(ApiException.Network(e))
} catch (e: IOException) {
    Result.failure(ApiException.Network(e))
} catch (e: Exception) {
    Result.failure(ApiException.Serialization(e))
}

private fun HttpException.toApiException(): ApiException {
    val code = code()
    val retryAfter = response()?.headers()?.get("Retry-After")?.toLongOrNull()
    val bodyMessage = response()?.errorBody().readErrorMessage()

    return when {
        code == 429 -> ApiException.RateLimited(
            retryAfterSeconds = retryAfter,
            message = bodyMessage ?: "Rate limited, try again shortly",
        )

        // A fallback for when the server sent no `error` field. The app ships no
        // API key, so the only credential this can be about is the user's session --
        // an earlier wording told the user to check a key they have no way to see.
        code == 401 || code == 403 -> ApiException.Unauthorized(
            code = code,
            message = bodyMessage ?: "Not authorized — sign in again or check the feature flag",
        )

        code == 404 -> ApiException.NotFound(bodyMessage ?: "Not found")
        code in 500..599 -> ApiException.Server(code, bodyMessage ?: "Server error ($code)")
        else -> ApiException.BadRequest(code, bodyMessage ?: "Request failed ($code)")
    }
}

/**
 * Pulls the `error` field out of `{"error": "..."}`, falling back to a raw
 * body snippet. The body is consumed, so callers must not read it again.
 */
private fun ResponseBody?.readErrorMessage(): String? = try {
    val raw = this?.string().orEmpty().trim()
    when {
        raw.isEmpty() -> null
        else -> ERROR_FIELD.find(raw)?.groupValues?.getOrNull(1)
            ?: raw.take(200).ifBlank { null }
    }
} catch (e: Exception) {
    null
}

private val ERROR_FIELD = "\"error\"\\s*:\\s*\"([^\"]*)\"".toRegex()
