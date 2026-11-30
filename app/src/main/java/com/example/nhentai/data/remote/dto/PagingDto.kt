package com.example.nhentai.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `PaginatedResponse[T]` — the envelope returned by every paginated endpoint.
 *
 * `total` is nullable because some endpoints cannot cheaply count the full
 * result set.
 */
@Serializable
data class PaginatedResponseDto<T>(
    val result: List<T>,
    @SerialName("num_pages") val numPages: Int,
    @SerialName("per_page") val perPage: Int = 25,
    val total: Int? = null,
) {
    /** 1-based index of the next page after [page], or null once the last page is reached. */
    fun nextPage(afterPage: Int): Int? = if (afterPage < numPages) afterPage + 1 else null

    val isEmpty: Boolean get() = result.isEmpty()
}
