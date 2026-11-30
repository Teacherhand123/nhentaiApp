package com.example.nhentai.data.download

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Answers "can this device actually reach the server?", quickly.
 *
 * # Why this exists
 *
 * Android's network constraints only report that an interface is up. A device
 * whose traffic is routed through a proxy that is no longer running -- the usual
 * situation for anyone who needs one at all -- satisfies every constraint while
 * every request to the server fails. WorkManager sees a healthy connection and
 * lets the worker run; the worker then fails every request.
 *
 * Checking the route explicitly, before committing to any of that, converts a
 * situation that looks like "the download is broken" into one that reads as "there
 * is no route right now". It also makes retrying cheap to reason about: a failure
 * that will not fix itself is not worth a retry budget.
 */
@Singleton
class ServerReachability @Inject constructor(
    okHttpClient: OkHttpClient,
) {

    /**
     * The app's client with short connection timeouts.
     *
     * `newBuilder()` keeps everything that matters for reaching the server -- the
     * proxy settings, the interceptor chain, the shared connection pool -- and
     * replaces only how long a call may hang. The connection timeout is the point:
     * a proxy that is not listening refuses immediately, but a *dead route* to it
     * hangs until the timeout expires, and the app-wide 30 seconds turns a missing
     * proxy into half an hour of waiting across a gallery.
     */
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /**
     * True when the server answers at all within [CONNECT_TIMEOUT_SECONDS].
     *
     * Deliberately tolerant of the answer and intolerant of silence: any HTTP
     * status means the route exists, including 4xx and 5xx, and those are handled
     * by the ordinary retry path once a real request is made. Only the absence of
     * any response -- which is what a missing proxy produces -- returns false.
     *
     * Blocking, so it belongs on a background dispatcher.
     */
    fun isReachable(): Boolean = try {
        val request = Request.Builder()
            // Served by the same host as the API, needs no credentials, and is
            // small enough that the check costs nothing when the connection works.
            .url(PROBE_URL)
            .head()
            .build()
        client.newCall(request).execute().close()
        true
    } catch (e: IOException) {
        Log.d(TAG, "probe failed: ${e.message}")
        // Anything that is not a route failure (an unexpected exception type) is
        // treated as reachable, so an unfamiliar error surfaces through the normal
        // path instead of being silently swallowed here.
        !e.isConnectivityFailure()
    }

    /** The client used for fetching pages: same proxy, shorter timeouts. */
    fun downloadClient(): OkHttpClient = client

    private companion object {
        const val TAG = "ServerReachability"
        const val PROBE_URL = "https://nhentai.net/favicon.ico"
        const val CONNECT_TIMEOUT_SECONDS = 5L
        const val READ_TIMEOUT_SECONDS = 20L
    }
}
