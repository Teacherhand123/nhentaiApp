package com.example.nhentai.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Removing one term from a query without disturbing the others.
 *
 * The thing that would go wrong if the deletion were done on whitespace: a quoted
 * value contains spaces, so `tag:"big breasts" x` cut on the nearest space leaves
 * `breasts"` behind and produces a query the parser rejects.
 */
class QueryTermsTest {

    /** The term whose text matches, as the capsule row would hand it over. */
    private fun term(text: String, needle: String): SearchToken =
        QueryTerms.of(text).first { it.text == needle }

    @Test
    fun `a middle term is removed and the gap closed`() {
        val text = "artist:foo tag:footjob pages:>10"
        val next = QueryTerms.without(text, term(text, "tag:footjob").range)
        assertEquals("artist:foo pages:>10", next)
    }

    @Test
    fun `the first term`() {
        val text = "artist:foo pages:>10"
        assertEquals("pages:>10", QueryTerms.without(text, term(text, "artist:foo").range))
    }

    @Test
    fun `the last term`() {
        val text = "artist:foo pages:>10"
        assertEquals("artist:foo", QueryTerms.without(text, term(text, "pages:>10").range))
    }

    @Test
    fun `the only term leaves an empty string`() {
        val text = "foot"
        assertEquals("", QueryTerms.without(text, term(text, "foot").range))
    }

    @Test
    fun `a quoted value goes in one piece`() {
        // The bug this exists for: cutting on whitespace would leave `breasts"`.
        val text = "tag:\"big breasts\" x"
        val next = QueryTerms.without(text, term(text, "tag:\"big breasts\"").range)
        assertEquals("x", next)
        assertTrue(SearchQueryParser.parse(next).isValid)
    }

    @Test
    fun `a quoted value in the middle keeps the terms around it`() {
        val text = "a tag:\"big breasts\" b"
        val next = QueryTerms.without(text, term(text, "tag:\"big breasts\"").range)
        assertEquals("a b", next)
    }

    @Test
    fun `a negated term keeps its sign`() {
        val text = "artist:foo -language:english"
        val next = QueryTerms.without(text, term(text, "-language:english").range)
        assertEquals("artist:foo", next)
    }

    @Test
    fun `the remainder still parses`() {
        val text = "language:chinese pages:>10 uploaded:<3d -tag:loli"
        listOf(
            "language:chinese",
            "pages:>10",
            "uploaded:<3d",
            "-tag:loli",
        ).forEach { needle ->
            val next = QueryTerms.without(text, term(text, needle).range)
            val parsed = SearchQueryParser.parse(next)
            assertTrue("'$next' should parse cleanly, got ${parsed.errors}", parsed.isValid)
        }
    }

    @Test
    fun `an out of range span leaves the query alone`() {
        val text = "a b"
        assertEquals(text, QueryTerms.without(text, 99 until 100))
    }
}
