package com.example.nhentai.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `TagResponse` — a tag of any type.
 *
 * Valid `type` values: `tag`, `artist`, `parody`, `character`, `group`,
 * `language`, `category`.
 */
@Serializable
data class TagDto(
    val id: Long,
    val type: String,
    val name: String,
    val slug: String,
    val url: String,
    val count: Int,
    val description: String? = null,
    @SerialName("is_community") val isCommunity: Boolean? = null,
    @SerialName("pending_describe_id") val pendingDescribeId: String? = null,
    /** Social links on artist/group tags; null unless explicitly requested. */
    val links: List<TagLinkDto>? = null,
)

/** `TagLink` — a social link on an artist or group tag. */
@Serializable
data class TagLinkDto(
    val id: Long? = null,
    val service: String,
    val label: String,
    val url: String,
    val handle: String,
)

/** Tag types accepted by `GET /tags/{tag_type}`. */
enum class TagType(val value: String) {
    TAG("tag"),
    ARTIST("artist"),
    PARODY("parody"),
    CHARACTER("character"),
    GROUP("group"),
    LANGUAGE("language"),
    CATEGORY("category"),
}

/** Sort order for `GET /tags/{tag_type}`. */
enum class TagSort(val value: String) {
    NAME("name"),
    POPULAR("popular"),
}
