package com.example.nhentai.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `UserMeResponse` — the payload of `GET /api/v2/user`.
 *
 * `email` is null when authenticating with an API key rather than a user token;
 * that is intentional server behaviour, not a bug.
 */
@Serializable
data class UserMeDto(
    val id: Long,
    val username: String,
    val slug: String,
    @SerialName("avatar_url") val avatarUrl: String = "",
    val theme: String? = null,
    @SerialName("is_staff") val isStaff: Boolean = false,
    @SerialName("is_superuser") val isSuperuser: Boolean = false,
    val roles: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    val about: String = "",
    @SerialName("favorite_tags") val favoriteTags: String = "",
    val email: String? = null,
)
