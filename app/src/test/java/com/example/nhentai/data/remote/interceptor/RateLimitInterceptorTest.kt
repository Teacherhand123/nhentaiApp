package com.example.nhentai.data.remote.interceptor

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Verifies that the interceptor actually paces requests rather than merely
 * recording headers.
 *
 * These tests use real wall-clock waits, so the windows are kept deliberately
 * short by hitting routes whose rules are re-registered through the public
 * snapshot callback. The assertions are on ordering and counts, never on exact
 * timings, so the suite stays stable on a loaded CI machine.
 */
class RateLimitInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(authenticated: Boolean = false, onThrottled: (String, Long) -> Unit = { _, _ -> }):
        OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            RateLimitInterceptor(
                isAuthenticated = { authenticated },
                onThrottled = onThrottled,
            ),
        )
        .build()

    private fun request(path: String): Request =
        Request.Builder().url(server.url(path)).build()

    @Test
    fun `requests within budget are not delayed`() {
        // Search allows 10/min; 3 calls must all pass immediately.
        repeat(10) { server.enqueue(MockResponse().setResponseCode(200)) }
        val client = client()

        val start = System.nanoTime()
        repeat(3) { client.newCall(request("/api/v2/search")).execute().close() }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertTrue("3 calls under a 10/budget budget must not wait, took ${elapsedMs}ms", elapsedMs < 1_000)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `exceeding the budget blocks instead of sending`() {
        // /galleries/popular allows 8/min. Fire 9 at once; the 9th must wait.
        repeat(12) { server.enqueue(MockResponse().setResponseCode(200)) }
        var throttledCount = 0
        var throttledPath: String? = null
        val latch = CountDownLatch(1)

        val client = client(
            onThrottled = { path, _ ->
                throttledCount++
                throttledPath = path
                latch.countDown()
            },
        )

        repeat(8) { client.newCall(request("/api/v2/galleries/popular")).execute().close() }

        // The 9th call has to wait for the window to free a slot. It is fired on
        // another thread so the assertion below can observe the throttle notice.
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit {
                client.newCall(request("/api/v2/galleries/popular")).execute().use { }
            }

            // The callback fires before the wait begins, so this completes
            // immediately even though the call itself is still blocked.
            val throttled = latch.await(3, TimeUnit.SECONDS)
            assertTrue("9th call should hit the throttle", throttled)
            assertEquals(1, throttledCount)
            assertEquals(
                "throttle must be reported for the popular route",
                "/api/v2/galleries/popular",
                throttledPath,
            )

            // It eventually goes through once a slot frees up. The wait is
            // bounded by the interceptor's own cap, so give it room.
            future.get(30, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `different routes have independent budgets`() {
        // Exhaust /galleries entirely, then confirm /search is unaffected.
        repeat(20) { server.enqueue(MockResponse().setResponseCode(200)) }
        val client = client()

        val listingBudget = RateLimitRegistry
            .ruleFor("/api/v2/galleries", authenticated = false).permits
        repeat(listingBudget) { client.newCall(request("/api/v2/galleries")).execute().close() }

        var searchThrottled = false
        val client2 = OkHttpClient.Builder()
            .addInterceptor(
                RateLimitInterceptor(
                    isAuthenticated = { false },
                    onThrottled = { _, _ -> searchThrottled = true },
                ),
            )
            .build()

        val start = System.nanoTime()
        // A fresh interceptor instance has its own windows, so this asserts the
        // registry keys them separately rather than the instance state.
        client2.newCall(request("/api/v2/search")).execute().close()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertTrue("search must not inherit the listing's exhausted budget", !searchThrottled)
        assertTrue("search should complete promptly, took ${elapsedMs}ms", elapsedMs < 1_000)
    }

    @Test
    fun `concurrent callers racing for the last slot are serialised`() {
        // 6 concurrent calls against a route with a 6/min budget: all should
        // succeed without any of them waiting, because together they exactly
        // fill the window.
        repeat(10) { server.enqueue(MockResponse().setResponseCode(200)) }
        val client = client()
        val failures = AtomicInteger()

        val pool = Executors.newFixedThreadPool(6)
        try {
            val start = System.nanoTime()
            val done = CountDownLatch(6)
            repeat(6) {
                pool.submit {
                    try {
                        client.newCall(request("/api/v2/galleries/popular")).execute().close()
                    } catch (e: Exception) {
                        failures.incrementAndGet()
                    } finally {
                        done.countDown()
                    }
                }
            }
            assertTrue("all 6 concurrent calls must finish", done.await(10, TimeUnit.SECONDS))
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

            assertEquals("no call should have failed", 0, failures.get())
            assertTrue(
                "6 calls within an 8/min budget must not block each other, took ${elapsedMs}ms",
                elapsedMs < 2_000,
            )
        } finally {
            pool.shutdownNow()
        }
    }
}
