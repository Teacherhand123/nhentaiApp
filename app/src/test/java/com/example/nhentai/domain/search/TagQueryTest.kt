package com.example.nhentai.domain.search

import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the tag → query conversion.
 *
 * The two things that can go wrong are using the wrong namespace (a bare word
 * matches far more than the tag does) and failing to quote a value with spaces
 * (the server splits it into separate terms).
 */
class TagQueryTest {

    private fun tag(name: String, kind: TagKind) = Tag(
        id = 1L,
        type = kind,
        name = name,
        slug = name.lowercase().replace(' ', '-'),
        count = 0,
        description = null,
    )

    @Test
    fun `artist uses the artist namespace`() {
        assertEquals("artist:foo", tag("foo", TagKind.ARTIST).toSearchQuery())
    }

    @Test
    fun `every namespace maps to its own name`() {
        assertEquals("character:bar", tag("bar", TagKind.CHARACTER).toSearchQuery())
        assertEquals("parody:baz", tag("baz", TagKind.PARODY).toSearchQuery())
        assertEquals("group:qux", tag("qux", TagKind.GROUP).toSearchQuery())
        assertEquals("language:english", tag("english", TagKind.LANGUAGE).toSearchQuery())
        assertEquals("category:manga", tag("manga", TagKind.CATEGORY).toSearchQuery())
        assertEquals("tag:sole-female", tag("sole-female", TagKind.TAG).toSearchQuery())
    }

    @Test
    fun `a value with spaces is quoted`() {
        assertEquals(
            "tag:\"big breasts\"",
            tag("big breasts", TagKind.TAG).toSearchQuery(),
        )
    }

    @Test
    fun `an unknown kind searches the bare name`() {
        // There is no namespace the server would recognise, so the closest useful
        // thing is the plain value.
        assertEquals("something", tag("something", TagKind.UNKNOWN).toSearchQuery())
    }

    @Test
    fun `generated queries parse without errors`() {
        // Whatever this produces has to be something the field accepts; otherwise
        // tapping a tag would land on a screen reporting a syntax error.
        val tags = listOf(
            tag("foo", TagKind.ARTIST),
            tag("big breasts", TagKind.TAG),
            tag("english", TagKind.LANGUAGE),
            tag("something", TagKind.UNKNOWN),
        )

        tags.forEach { tag ->
            val query = tag.toSearchQuery()
            val parsed = SearchQueryParser.parse(query)
            assertTrue(
                "generated query $query should parse, got ${parsed.errors}",
                parsed.isValid,
            )
        }
    }
}
