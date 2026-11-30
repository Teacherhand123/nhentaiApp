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

/**
 * The tag taxonomy used by nhentai.
 *
 * [displayOrder] puts the groups in the order someone reads a gallery: who made
 * it, what it is based on, who is in it, what it is -- then the free-form tags,
 * which are the numerous ones and the least useful as a starting point.
 */
enum class TagKind(
    val apiValue: String,
    val label: String,
    /** Lower sorts first. */
    val displayOrder: Int,
) {
    ARTIST("artist", "Artist", 0),
    GROUP("group", "Group", 1),
    PARODY("parody", "Parody", 2),
    CHARACTER("character", "Character", 3),
    LANGUAGE("language", "Language", 4),
    CATEGORY("category", "Category", 5),
    TAG("tag", "Tag", 6),
    UNKNOWN("unknown", "Other", 7),
    ;

    companion object {
        fun fromApi(value: String): TagKind =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: UNKNOWN
    }
}
