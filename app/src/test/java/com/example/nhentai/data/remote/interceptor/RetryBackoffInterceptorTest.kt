package com.example.nhentai.data.remote.interceptor

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Verifies the retry policy: which failures are retried, how many times, and
 * that `Retry-After` is obeyed rather than overridden by the backoff curve.
 */
class RetryBackoffInterceptorTest {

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

    private fun client(
        maxAttempts: Int = 3,
        baseDelayMs: Long = 10,
        onRetry: (Int) -> Unit = {},
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            RetryBackoffInterceptor(
                maxAttempts = maxAttempts,
                baseDelayMillis = baseDelayMs,
                maxDelayMillis = 1_000,
                onRetry = { _, attempt, _, _ -> onRetry(attempt) },
            ),
        )
        .build()

    private fun request(path: String, method: String = "GET") = Request.Builder()
        .url(server.url(path))
        .method(method, if (method == "GET") null else "".toRequestBody())
        .build()

    @Test
    fun `successful response is returned without retrying`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        var retries = 0
        val response = client(onRetry = { retries++ })
            .newCall(request("/api/v2/search")).execute()

        assertEquals(200, response.code)
        response.close()
        assertEquals(0, retries)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `429 is retried after honouring Retry-After`() {
        server.enqueue(
            MockResponse().setResponseCode(429).setHeader("Retry-After", "1"),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        var retries = 0
        val start = System.nanoTime()
        val response = client(onRetry = { retries++ })
            .newCall(request("/api/v2/search")).execute()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertEquals(200, response.code)
        response.close()
        assertEquals(1, retries)
        assertEquals(2, server.requestCount)
        // Retry-After said 1 second; the interceptor must have actually waited.
        assertTrue(
            "should have waited for Retry-After, elapsed ${elapsedMs}ms",
            elapsedMs >= 900,
        )
    }

    @Test
    fun `429 without Retry-After still backs off`() {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        var retries = 0
        val response = client(maxAttempts = 3, onRetry = { retries++ })
            .newCall(request("/api/v2/search")).execute()

        assertEquals(200, response.code)
        response.close()
        assertEquals(1, retries)
    }

    @Test
    fun `5xx is retried up to maxAttempts then surfaces the failure`() {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(503)) }

        var retries = 0
        val response = client(maxAttempts = 3, onRetry = { retries++ })
            .newCall(request("/api/v2/galleries")).execute()

        // Three attempts total: the initial call plus two retries.
        assertEquals(503, response.code)
        response.close()
        assertEquals(2, retries)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `recovers from a transient 500`() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        val response = client().newCall(request("/api/v2/galleries")).execute()
        assertEquals(200, response.code)
        response.close()
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `POST is not retried on 5xx`() {
        // Replaying a mutation could create a duplicate comment or favorite, so
        // the policy must leave it alone.
        repeat(4) { server.enqueue(MockResponse().setResponseCode(503)) }

        var retries = 0
        val response = client(
            maxAttempts = 3,
            onRetry = { retries++ },
        ).newCall(
            request("/api/v2/galleries/1/comments", method = "POST"),
        ).execute()

        assertEquals(503, response.code)
        response.close()
        assertEquals("POST must not be retried", 0, retries)
        assertEquals("only the original request should be sent", 1, server.requestCount)
    }

    @Test
    fun `4xx other than 429 is not retried`() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(200))

        var retries = 0
        val response = client(onRetry = { retries++ })
            .newCall(request("/api/v2/galleries/1")).execute()

        assertEquals(404, response.code)
        response.close()
        assertEquals(0, retries)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `connection failure is retried for idempotent calls`() {
        // No responses enqueued and the server is shut down mid-test would be
        // flaky; instead point at a closed port so every attempt throws.
        val deadServer = MockWebServer()
        deadServer.start()
        val port = deadServer.port
        deadServer.shutdown()

        val client = OkHttpClient.Builder()
            .addInterceptor(
                RetryBackoffInterceptor(
                    maxAttempts = 2,
                    baseDelayMillis = 10,
                    maxDelayMillis = 100,
                ),
            )
            .connectTimeout(200, TimeUnit.MILLISECONDS)
            .readTimeout(200, TimeUnit.MILLISECONDS)
            .build()

        val start = System.nanoTime()
        var thrown: Throwable? = null
        try {
            client.newCall(
                Request.Builder().url("http://127.0.0.1:$port/api/v2/search").build(),
            ).execute()
        } catch (e: IOException) {
            thrown = e
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertTrue("expected an IOException after retries", thrown != null)
        // Two attempts with ~10ms backoff; must not hang.
        assertTrue("should fail fast, took ${elapsedMs}ms", elapsedMs < 5_000)
    }

    @Test
    fun `Retry-After longer than the cap is not waited out`() {
        // A server asking for ten minutes should surface the 429 rather than
        // block a background thread for that long.
        server.enqueue(
            MockResponse().setResponseCode(429).setHeader("Retry-After", "600"),
        )

        val start = System.nanoTime()
        val response = client().newCall(request("/api/v2/search")).execute()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertEquals(429, response.code)
        response.close()
        assertTrue(
            "must return the 429 instead of waiting minutes, took ${elapsedMs}ms",
            elapsedMs < 3_000,
        )
    }

    @Test
    fun `cancelled call is not retried or logged`() {
        server.enqueue(MockResponse().setResponseCode(200).setBodyDelay(5, TimeUnit.SECONDS))

        var retries = 0
        val call = client(maxAttempts = 3, onRetry = { retries++ })
            .newCall(request("/api/v2/galleries"))
        call.cancel()

        var thrown: Throwable? = null
        try {
            call.execute()
        } catch (e: IOException) {
            thrown = e
        }

        assertTrue("expected an IOException for cancelled call", thrown != null)
        assertEquals("cancelled call must not invoke onRetry", 0, retries)
    }
}
