package com.example.nhentai.domain.model

/** Domain model for a tag. */
data class Tag(
    val id: Long,
    val type: TagKind,
    val name: String,
    val slug: String,
    val count: Int,
    val description: String?,
)

/** The tag taxonomy used by nhentai. */
enum class TagKind(val apiValue: String, val label: String) {
    TAG("tag", "Tag"),
    ARTIST("artist", "Artist"),
    PARODY("parody", "Parody"),
    CHARACTER("character", "Character"),
    GROUP("group", "Group"),
    LANGUAGE("language", "Language"),
    CATEGORY("category", "Category"),
    UNKNOWN("unknown", "Unknown"),
    ;

    companion object {
        fun fromApi(value: String): TagKind =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: UNKNOWN
    }
}
