package com.example.nhentai.domain.search

import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind

/**
 * Turns a tag into the search syntax that finds galleries carrying it.
 *
 * The server understands `namespace:value`, where the namespace is the tag's kind
 * (`artist`, `character`, `parody`, ...) and the value is its name. Using the
 * namespace matters: `language:english` and a bare `english` are not the same
 * query, and the bare form would also match galleries that merely mention the
 * word.
 *
 * Values containing spaces or quotes have to be quoted, or the server reads them
 * as several terms. That is the same escaping the query parser expects, so a
 * generated query round-trips through [SearchQueryParser] without errors.
 */
fun Tag.toSearchQuery(): String {
    val namespace = when (type) {
        // Everything else maps 1:1 to the server's namespaces.
        TagKind.ARTIST -> "artist"
        TagKind.GROUP -> "group"
        TagKind.PARODY -> "parody"
        TagKind.CHARACTER -> "character"
        TagKind.LANGUAGE -> "language"
        TagKind.CATEGORY -> "category"
        TagKind.TAG -> "tag"
        // An unknown kind has no namespace the server would recognise; searching
        // the plain name is the closest useful thing.
        TagKind.UNKNOWN -> null
    }

    if (namespace == null) return quoteIfNeeded(name)

    return "$namespace:${quoteIfNeeded(name)}"
}

/**
 * Quotes a value when the syntax requires it.
 *
 * Any value with whitespace would otherwise be split into separate terms, and an
 * embedded quote would end the phrase early. Backslashes are not an escape the
 * server documents, so a quote inside a value cannot be represented -- the
 * surrounding quotes are simply omitted in that case rather than producing
 * something that parses differently from what was meant.
 */
private fun quoteIfNeeded(value: String): String = when {
    value.contains('"') -> value
    value.any { it.isWhitespace() } -> "\"$value\""
    else -> value
}
