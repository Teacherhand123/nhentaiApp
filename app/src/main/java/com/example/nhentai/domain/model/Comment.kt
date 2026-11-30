package com.example.nhentai.domain.model

/** Domain model for a gallery comment. */
data class Comment(
    val id: Long,
    val galleryId: Long,
    val authorName: String,
    val authorAvatarUrl: String,
    val postedAtEpochSeconds: Long,
    val body: String,
)

/** Domain model for the CDN configuration used to build image URLs. */
data class CdnConfig(
    val imageServers: List<String>,
    val thumbServers: List<String>,
) {
    val hasImageServers: Boolean get() = imageServers.isNotEmpty()
    val hasThumbServers: Boolean get() = thumbServers.isNotEmpty()

    companion object {
        /** Used until `GET /config` responds, so a failure still renders something. */
        val Fallback = CdnConfig(
            imageServers = listOf("https://i1.nhentai.net", "https://i2.nhentai.net", "https://i3.nhentai.net"),
            thumbServers = listOf("https://t1.nhentai.net", "https://t2.nhentai.net", "https://t3.nhentai.net"),
        )
    }
}

/** Site-wide announcement shown on the home screen, when the server provides one. */
data class Announcement(
    val message: String,
    val links: List<AnnouncementLink>,
)

data class AnnouncementLink(
    val text: String,
    val url: String,
)

/** Result of a paginated query, in domain terms. */
data class Paged<T>(
    val items: List<T>,
    val page: Int,
    val totalPages: Int,
    val total: Int?,
) {
    val hasMore: Boolean get() = page < totalPages
}
