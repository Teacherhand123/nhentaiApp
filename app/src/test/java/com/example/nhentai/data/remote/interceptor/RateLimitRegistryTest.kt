package com.example.nhentai.data.remote.interceptor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies that routes map to the budgets documented by the nhentai API.
 *
 * The numbers themselves matter less than the distinctions: `/search` (10/min)
 * must not share a bucket with `/galleries` (15/min), and a gallery detail must
 * not be charged to the same budget as the listing it was opened from.
 */
class RateLimitRegistryTest {

    @Test
    fun `search uses its own tight anonymous budget`() {
        val rule = RateLimitRegistry.ruleFor("/api/v2/search", authenticated = false)
        assertEquals(10, rule.permits)
        assertEquals(MINUTE, rule.windowMillis)
    }

    @Test
    fun `search budget doubles when authenticated`() {
        val anon = RateLimitRegistry.ruleFor("/api/v2/search", authenticated = false)
        val auth = RateLimitRegistry.ruleFor("/api/v2/search", authenticated = true)
        assertEquals(10, anon.permits)
        assertEquals(20, auth.permits)
    }

    @Test
    fun `popular is the tightest route`() {
        val popular = RateLimitRegistry.ruleFor("/api/v2/galleries/popular", authenticated = false)
        val listing = RateLimitRegistry.ruleFor("/api/v2/galleries", authenticated = false)
        assertEquals(8, popular.permits)
        assertEquals(15, listing.permits)
        assertTrue(
            "popular must be stricter than the general listing",
            popular.permits < listing.permits,
        )
    }

    @Test
    fun `popular is not swallowed by the gallery detail rule`() {
        // `/galleries/popular` has the same segment count as `/galleries/{id}`,
        // so ordering in the table is what keeps them apart.
        val popular = RateLimitRegistry.ruleFor("/api/v2/galleries/popular", authenticated = false)
        val detail = RateLimitRegistry.ruleFor("/api/v2/galleries/123456", authenticated = false)
        assertNotEquals(popular.permits, detail.permits)
        assertEquals(8, popular.permits)
        assertEquals(20, detail.permits)
    }

    @Test
    fun `gallery ids share one budget regardless of the id`() {
        val a = RateLimitRegistry.ruleFor("/api/v2/galleries/111", authenticated = false)
        val b = RateLimitRegistry.ruleFor("/api/v2/galleries/999999", authenticated = false)
        assertEquals(a.permits, b.permits)
    }

    @Test
    fun `related has its own tighter budget`() {
        val related = RateLimitRegistry.ruleFor("/api/v2/galleries/123/related", authenticated = false)
        assertEquals(12, related.permits)
    }

    @Test
    fun `unknown routes fall back to the default`() {
        val rule = RateLimitRegistry.ruleFor("/api/v2/some/new/endpoint", authenticated = false)
        assertTrue("fallback must be generous", rule.permits >= 30)
    }

    @Test
    fun `query string and trailing slash do not change the rule`() {
        val plain = RateLimitRegistry.ruleFor(
            RateLimitRegistry.normalize("/api/v2/search"),
            authenticated = false,
        )
        val withQuery = RateLimitRegistry.ruleFor(
            RateLimitRegistry.normalize("/api/v2/search?query=cat&page=2"),
            authenticated = false,
        )
        assertEquals(plain.permits, withQuery.permits)
    }

    @Test
    fun `normalize strips query and trailing slash`() {
        assertEquals("/api/v2/search", RateLimitRegistry.normalize("/api/v2/search?query=x"))
        assertEquals("/api/v2/galleries", RateLimitRegistry.normalize("/api/v2/galleries/"))
        assertEquals("/", RateLimitRegistry.normalize("/"))
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
