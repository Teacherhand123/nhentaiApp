package com.example.nhentai.ui.feature.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import com.example.nhentai.domain.search.SearchQueryParser
import com.example.nhentai.domain.search.SearchTokenKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the mapping from parsed tokens to styled text.
 *
 * The colours themselves are a theme decision; what these tests check is that the
 * right *token* gets the right kind of emphasis, and that a stale token list
 * cannot make the builder throw.
 */
class SearchHighlightTest {

    private val colours = SearchTokenColours(
        keyword = Color.White,
        phrase = Color.Blue,
        filter = Color.Green,
        numeric = Color.Yellow,
        date = Color.Yellow,
        negated = Color.Red,
        invalid = Color.Red,
    )

    @Test
    fun `plain keyword gets the keyword colour`() {
        val query = "cat"
        val parsed = SearchQueryParser.parse(query)
        val style = colourFor(parsed.tokens.single(), colours)
        assertEquals(SearchTokenKind.Keyword, parsed.tokens.single().kind)
        assertEquals(colours.keyword, style.color)
    }

    @Test
    fun `phrase gets the phrase colour`() {
        val parsed = SearchQueryParser.parse("\"big breasts\"")
        assertEquals(colours.phrase, colourFor(parsed.tokens.single(), colours).color)
    }

    @Test
    fun `filter gets the filter colour`() {
        val parsed = SearchQueryParser.parse("artist:foo")
        assertEquals(colours.filter, colourFor(parsed.tokens.single(), colours).color)
    }

    @Test
    fun `numeric filter gets the numeric colour`() {
        val parsed = SearchQueryParser.parse("pages:>10")
        assertEquals(colours.numeric, colourFor(parsed.tokens.single(), colours).color)
    }

    @Test
    fun `date filter gets the date colour`() {
        val parsed = SearchQueryParser.parse("uploaded:<7d")
        assertEquals(colours.date, colourFor(parsed.tokens.single(), colours).color)
    }

    @Test
    fun `negation overrides the token's own colour`() {
        // A negated filter is primarily something being excluded; colouring it as
        // a normal filter would hide that.
        val parsed = SearchQueryParser.parse("-artist:foo")
        val token = parsed.tokens.single()
        assertEquals(SearchTokenKind.Filter, token.kind)
        assertTrue(token.negated)
        assertEquals(colours.negated, colourFor(token, colours).color)
    }

    @Test
    fun `invalid token is red and underlined`() {
        val parsed = SearchQueryParser.parse("pages:abc")
        val style: SpanStyle = colourFor(parsed.tokens.single(), colours)
        assertEquals(colours.invalid, style.color)
        // Underline as well as colour: the extra signal survives greyscale and
        // colour blindness.
        assertEquals(TextDecoration.Underline, style.textDecoration)
    }

    @Test
    fun `highlighted text covers every token range`() {
        val query = "artist:foo pages:>10 -\"bad tag\""
        val parsed = SearchQueryParser.parse(query)
        val annotated = buildHighlightedQuery(query, parsed.tokens, colours)

        assertEquals("the whole string is preserved", query, annotated.text)
        assertEquals(
            "one span per token",
            parsed.tokens.size,
            annotated.spanStyles.size,
        )
    }

    @Test
    fun `stale token ranges do not throw`() {
        // The field re-renders from the token list; if an edit lands between the
        // parse and the draw, a range could point past the end.
        val parsed = SearchQueryParser.parse("artist:foo pages:>10")
        val shorter = "art"

        val annotated = buildHighlightedQuery(shorter, parsed.tokens, colours)

        assertEquals(shorter, annotated.text)
        assertTrue(
            "out-of-range tokens are skipped, not applied",
            annotated.spanStyles.size < parsed.tokens.size,
        )
    }

    @Test
    fun `empty query yields unspanned text`() {
        val annotated = buildHighlightedQuery("", emptyList(), colours)
        assertEquals("", annotated.text)
        assertTrue(annotated.spanStyles.isEmpty())
    }
}
