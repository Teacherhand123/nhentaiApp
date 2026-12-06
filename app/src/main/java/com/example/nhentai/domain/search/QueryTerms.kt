package com.example.nhentai.domain.search

/**
 * The terms of a query, and how to take one back out.
 *
 * The search screen shows what the results are for as a row of removable capsules.
 * That needs two things the parser already produces -- the token list, and each
 * token's range in the source string -- plus one operation it does not: deleting a
 * term without disturbing the ones around it.
 *
 * Pure, so the arithmetic of "which characters go" is testable without a screen. The
 * ranges matter: a term can be `tag:"big breasts"` with spaces inside it, and cutting
 * on whitespace would leave `breasts"` behind.
 */
object QueryTerms {

    /** The terms of [text], in the order they appear. */
    fun of(text: String): List<SearchToken> = SearchQueryParser.parse(text).tokens

    /**
     * [text] with the term at [range] removed.
     *
     * Rebuilt from the two halves rather than by subtracting a span from a string:
     * the gap left behind has to be closed, and closing it means deciding whether a
     * space belongs to the term that was removed or to its neighbour. Trimming both
     * halves and rejoining with a single space makes that decision once, and it is
     * the right one for every case -- `a b c` minus `b` is `a c`, `a` minus `a` is
     * `""`, and `tag:"big breasts" x` minus the first term is `x` rather than ` x`.
     *
     * Nothing else in the string is touched: a space inside a quoted value is part of
     * that value, which is why this does not normalise whitespace across the whole
     * query. Collapsing runs of spaces would silently rewrite `title:"a  b"`.
     */
    fun without(text: String, range: IntRange): String {
        if (range.first < 0 || range.last >= text.length || range.isEmpty()) return text

        val before = text.substring(0, range.first).trimEnd()
        val after = text.substring(range.last + 1).trimStart()

        return when {
            before.isEmpty() -> after
            after.isEmpty() -> before
            else -> "$before $after"
        }
    }
}
