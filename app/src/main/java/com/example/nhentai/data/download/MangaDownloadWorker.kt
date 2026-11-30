package com.example.nhentai.data.download

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.nhentai.data.local.download.DownloadMeta
import com.example.nhentai.data.local.download.DownloadMetaStore
import com.example.nhentai.data.local.download.DownloadPaths
import com.example.nhentai.data.local.download.DownloadTag
import com.example.nhentai.data.local.download.DownloadTitle
import com.example.nhentai.domain.model.GalleryPage
import com.example.nhentai.domain.repository.GalleryRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Downloads one whole gallery.
 *
 * # Why the pages are fetched here rather than as separate work items
 *
 * One work item per page is the more resilient arrangement in principle -- a drop
 * in connectivity costs one page instead of the gallery. In practice WorkManager
 * runs as many workers as its executor allows, so a seventy-nine page gallery hit
 * the CDN as a fifty-way burst and started collecting `429`s, and the pages that
 * did land were then stuck behind a queue of retries.
 *
 * Keeping the loop here makes the concurrency something this class controls
 * directly. The trade is that an interrupted gallery restarts its *coordination*
 * on the next run -- but not its downloads: pages already on disk are skipped, so
 * the wasted work is one directory listing.
 */
@HiltWorker
class MangaDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val galleryRepository: GalleryRepository,
    private val paths: DownloadPaths,
    private val metaStore: DownloadMetaStore,
    private val reachability: ServerReachability,
) : CoroutineWorker(context, params) {

    private val permits = Semaphore(MAX_CONCURRENT_PAGES)

    /** Paces requests independently of how many slots are free. */
    private val rate = TokenBucket(REQUESTS_PER_SECOND)

    /** Cached: the client keeps its pool and proxy setup. */
    private val downloadClient by lazy { reachability.downloadClient() }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val galleryId = inputData.getLong(KEY_GALLERY_ID, 0L)
        if (galleryId == 0L) return@withContext Result.failure()

        // Check the route before asking for anything.
        //
        // The gallery request itself goes through the app's shared client, which
        // allows 30 seconds per attempt -- right for something the user is waiting
        // on, but it means a missing proxy costs half a minute just to discover
        // the obvious. A quick probe against the same host with a short timeout
        // answers that in a couple of seconds, and when it fails there is no point
        // starting a download whose every request would fail the same way.
        if (!reachability.isReachable()) {
            Log.w(TAG, "server unreachable, not starting gallery $galleryId")
            // Pages from an earlier run may already be here. Without a record they
            // are invisible to the downloads screen -- occupied space with no way
            // to finish or remove it -- so one is written from what the folder
            // alone can say.
            ensureDescribable(galleryId)
            return@withContext Result.failure()
        }

        val detail = galleryRepository.getGalleryDetail(galleryId).getOrElse { error ->
            Log.w(TAG, "could not load gallery $galleryId", error)

            // The same distinction that governs the page loop applies here, and it
            // matters even more: this is the *first* request, so a proxy that has
            // gone away fails it before any page is ever attempted. Retrying would
            // cost the full 30-second API timeout on every attempt, five times
            // over, to learn what is already known -- the server cannot be
            // reached. Stopping here leaves the gallery queued as resumable and
            // returns control to the user, who is the only one who can fix a proxy.
            if (error.isConnectivityFailure()) {
                Log.w(TAG, "server unreachable, not retrying gallery $galleryId")
                ensureDescribable(galleryId)
                return@withContext Result.failure()
            }
            return@withContext retryOrFail()
        }

        // Publish what the gallery is before fetching anything.
        //
        // The metadata file is only written once every page is in, so until then
        // the downloads screen has no way to know how long the bar should be --
        // it would sit on an indeterminate spinner for the whole transfer. The
        // page count and the title are already known at this point, so they are
        // reported through the work info, which the repository polls.
        setProgress(
            workDataOf(
                // Repeats the gallery id here rather than relying on the input
                // data: the repository finds running downloads through the
                // progress of every tagged request, and the input data is not
                // part of that.
                KEY_GALLERY_ID to galleryId,
                PROGRESS_PAGE_COUNT to detail.pages.size,
                PROGRESS_TITLE to detail.prettyTitle,
                PROGRESS_THUMBNAIL to detail.thumbnailUrl,
            ),
        )

        // Record the gallery *before* downloading any of it.
        //
        // This is the change that stops a half-finished gallery from vanishing.
        // Until the metadata existed only in the completion path, a run that ended
        // anywhere else -- a cancelled coroutine, a killed process, an early return
        // on a dead route -- left pages on disk that nothing could describe, so the
        // downloads screen showed nothing and the bytes could not be resumed or
        // deleted. Writing a partial record here means every page that lands from
        // now on already has a gallery attached to it.
        writeMeta(galleryId, detail, complete = false)

        val onDisk = paths.existingPages(galleryId)
        val missing = detail.pages.filterNot { page ->
            onDisk[page.number]?.let { it.length() > 0 } == true
        }

        Log.d(TAG, "gallery $galleryId: ${detail.pages.size} pages, ${missing.size} to fetch")

        val outcome = downloadAll(galleryId, missing)

        // Every page present: write the metadata that makes the folder readable.
        if (outcome.failedPages.isEmpty()) {
            writeMeta(galleryId, detail, complete = true)
            Log.d(TAG, "gallery $galleryId complete")
            Result.success()
        } else {
            Log.w(
                TAG,
                "gallery $galleryId: ${outcome.failedPages.size} pages failed" +
                    if (outcome.unreachable) " (server unreachable, stopped early)" else "",
            )
            // Record the partial download before giving up on this run.
            //
            // Without this a gallery that was interrupted -- by a dropped
            // connection, by the system killing the worker, by the retry budget
            // running out -- leaves a folder of images and nothing else. The
            // downloads screen reads its list from the metadata, so those pages
            // would be invisible: megabytes on disk with no way to resume or
            // delete them. Writing a partial record makes the folder describable.
            writeMeta(galleryId, detail, complete = false)

            if (outcome.unreachable) {
                // The server could not be reached at all. Retrying would be
                // pointless: WorkManager's network constraint only says "there is
                // a connection", and a device behind a proxy that has gone away
                // satisfies it while nothing can actually be fetched. Burning the
                // retry budget on that would also squander the allowance meant for
                // a genuine blip, and every attempt costs minutes of failing
                // requests. The download stops here and waits to be resumed by
                // hand, which is also the only way the user learns what happened.
                Log.w(TAG, "gallery $galleryId: giving up until the server is reachable")
                Result.failure()
            } else {
                // Some pages failing is worth another run: the ones that succeeded
                // are skipped next time, so a retry only costs the stragglers.
                retryOrFail()
            }
        }
    }

    /**
     * Gives the folder a metadata file if it has pages but no record.
     *
     * The only thing that can go wrong from here is a page folder nobody can see,
     * so the check is deliberately narrow: metadata already present means an
     * earlier run described the gallery, and nothing here could say more than it
     * did. No pages means there is nothing to describe.
     *
     * What gets written is the minimum the downloads screen needs to draw a
     * resumable card: the id, and how many pages are there. The page *count* is
     * left at zero because it is only known from the API, and a zero count is what
     * makes the card show a preparing state rather than a wrong progress bar.
     */
    private suspend fun ensureDescribable(galleryId: Long) {
        if (paths.metaFile(galleryId).exists()) return

        val present = paths.existingPages(galleryId).count { it.value.length() > 0 }
        if (present == 0) return

        Log.d(TAG, "describing orphaned folder $galleryId ($present pages)")
        metaStore.write(
            DownloadMeta(
                galleryId = galleryId,
                // Neither is recoverable without the API. The downloads screen
                // treats a blank media id as "no cover" and a zero page count as
                // "not started", which is exactly right for a folder whose
                // gallery was never fetched.
                mediaId = "",
                title = DownloadTitle(
                    english = "Gallery $galleryId",
                    japanese = null,
                    pretty = "Gallery $galleryId",
                ),
                pageCount = 0,
                downloadedPages = present,
                totalBytes = paths.galleryBytes(galleryId),
                completedAtEpochSeconds = 0,
            ),
        )
    }

    /**
     * Thrown to stop the run when the request has been cancelled.
     *
     * Distinct from [ServerUnreachable]: this propagates out of `doWork` as a
     * cancellation rather than being swallowed, and nothing is written on the way
     * out -- the folder is being removed by whoever cancelled.
     */
    private class Cancelled : Exception()

    /**
     * Fetches [pages], at most [MAX_CONCURRENT_PAGES] at a time.
     *
     * # Why it can stop early
     *
     * When the server cannot be reached at all -- typically because the device
     * needs a proxy and the proxy is gone -- every single page fails, and without
     * a guard the whole list is walked before anything notices. On a long gallery
     * that is hundreds of requests, each retried three times with a backoff
     * between, spent waiting on a route that does not exist.
     *
     * So consecutive failures are counted, and once [UNREACHABLE_THRESHOLD] in a
     * row have failed the rest are abandoned. The count resets on any success, so
     * a slow or flaky connection is not mistaken for a dead one -- only a run of
     * failures with nothing succeeding in between trips it.
     *
     * @return what could be fetched, and whether the run was cut short.
     */
    private suspend fun downloadAll(
        galleryId: Long,
        pages: List<GalleryPage>,
    ): DownloadOutcome {
        val failed = ConcurrentLinkedQueue<Int>()
        val consecutiveFailures = AtomicInteger(0)

        try {
            coroutineScope {
                pages.forEach { page ->
                    launch {
                        // Checked before taking a slot as well as after, because the
                        // wait for one can be long on a busy run: without this, a
                        // cancelled download would still start every page that was
                        // queued behind the semaphore.
                        if (isStopped) throw Cancelled()

                        permits.withPermit {
                            if (isStopped) throw Cancelled()

                            // Rate first, then request: the wait is what keeps the
                            // pattern below the CDN's tolerance, and holding a slot
                            // while waiting would waste the concurrency budget.
                            rate.acquire()

                            // And again after the rate limiter, which is the last
                            // point a page can be dropped before a request is made.
                            if (isStopped) throw Cancelled()

                            val failedHere = fetchWithRetry(galleryId, page)
                            if (failedHere != null) {
                                failed += failedHere
                                val streak = consecutiveFailures.incrementAndGet()
                                Log.d(
                                    TAG,
                                    "page $failedHere failed ($streak in a row)",
                                )
                                if (streak >= UNREACHABLE_THRESHOLD) {
                                    Log.w(
                                        TAG,
                                        "$streak consecutive failures — server looks " +
                                            "unreachable, abandoning the remaining pages",
                                    )
                                    throw ServerUnreachable()
                                }
                            } else {
                                // Anything that worked proves the route is alive.
                                consecutiveFailures.set(0)
                            }
                        }
                    }
                }
            }
        } catch (_: ServerUnreachable) {
            // Expected: the guard fired and cancelled the remaining work. The
            // pages that were in flight are simply part of the missing set.
        } catch (_: Cancelled) {
            // Expected: the request was cancelled. This one rethrows rather than
            // being swallowed -- `doWork` has to know not to write anything.
            throw kotlinx.coroutines.CancellationException("download cancelled")
        }

        return DownloadOutcome(
            failedPages = failed.toList(),
            unreachable = consecutiveFailures.get() >= UNREACHABLE_THRESHOLD,
        )
    }

    /** What a run managed to fetch, and whether it was cut short. */
    private data class DownloadOutcome(
        val failedPages: List<Int>,
        /** True when the run was abandoned because nothing could be reached. */
        val unreachable: Boolean,
    )

    /** Thrown to cancel the remaining pages once the server is known to be down. */
    private class ServerUnreachable : Exception()

    /**
     * Fetches one page, retrying a few times before giving up.
     *
     * The retry lives here rather than in WorkManager because a single bad page
     * should not fail the whole gallery, and WorkManager's backoff applies per work
     * item -- which would mean restarting every page.
     *
     * @return the page number when every attempt failed, null on success.
     */
    private suspend fun fetchWithRetry(galleryId: Long, page: GalleryPage): Int? {
        val target = paths.pageFile(galleryId, page)
        if (target.exists() && target.length() > 0) return null

        repeat(PAGE_ATTEMPTS) { attempt ->
            try {
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, "${target.name}.part")
                try {
                    download(page.imageUrl, temp)

                    // The download can take a second, and the gallery may have been
                    // deleted during it. Without this check the rename would put a
                    // page back into a folder the user just removed -- and since
                    // `mkdirs` above recreated that folder, the result is a stray
                    // directory holding one or two pages and no metadata.
                    if (isStopped) throw Cancelled()

                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                } finally {
                    if (temp.exists()) temp.delete()
                }
                return null
            } catch (e: IOException) {
                val rateLimited = e.message?.contains("429") == true
                Log.d(TAG, "page ${page.number} attempt $attempt failed: ${e.message}")

                // A connection that never opened will not open on a second try.
                // These failures are handed up immediately so the caller's
                // consecutive-failure count reaches its threshold in seconds; the
                // three attempts below are meant for a request that was answered
                // badly, not for a route that does not exist.
                if (e.isConnectivityFailure()) return page.number

                // A 429 means "slow down", not "this page is gone", so back off
                // and try again rather than spending an attempt budget on it.
                if (attempt < PAGE_ATTEMPTS - 1) {
                    delay(if (rateLimited) RATE_LIMIT_BACKOFF_MS else BACKOFF_MS * (attempt + 1))
                }
            }
        }
        return page.number
    }

    private fun download(url: String, destination: File) {
        val request = Request.Builder().url(url).build()
        // `downloadClient`, not the app's shared client: the shared one waits 30
        // seconds for a connection, which is right for an API call that the user is
        // waiting on but wrong for a page image. A batch of pages behind a proxy
        // that is not running would spend half an hour discovering that, whereas
        // with a short connect timeout the whole gallery gives up in seconds.
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body
            destination.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
    }

    /**
     * Writes the gallery's metadata.
     *
     * @param complete true when every page is present. A partial record stores how
     *   many pages actually landed, which is what lets the downloads screen tell a
     *   finished gallery from one that can be resumed -- and lets the resume point
     *   be read without walking the folder.
     */
    private suspend fun writeMeta(
        galleryId: Long,
        detail: com.example.nhentai.domain.model.GalleryDetail,
        complete: Boolean,
    ) {
        // Counted from disk rather than assumed, so a partial record cannot claim
        // pages it does not have.
        val presentPages = paths.existingPages(galleryId)
            .count { it.value.length() > 0 }

        val meta = DownloadMeta(
            galleryId = galleryId,
            mediaId = detail.mediaId,
            title = DownloadTitle(
                english = detail.title,
                japanese = detail.japaneseTitle,
                pretty = detail.prettyTitle,
            ),
            uploadDateEpochSeconds = detail.uploadDateEpochSeconds,
            favoriteCount = detail.favoriteCount,
            pageCount = detail.pageCount,
            downloadedPages = if (complete) detail.pageCount else presentPages,
            totalBytes = paths.galleryBytes(galleryId),
            // Zero marks a gallery that was never finished; the downloads screen
            // uses that to sort finished work above work in progress.
            completedAtEpochSeconds = if (complete) System.currentTimeMillis() / 1000 else 0L,
            tags = detail.tags.map { tag ->
                DownloadTag(
                    id = tag.id,
                    type = tag.type.apiValue,
                    name = tag.name,
                    slug = tag.slug,
                )
            },
        )
        metaStore.write(meta)
    }

    /** Gives up after [MAX_ATTEMPTS] runs, otherwise asks WorkManager for another. */
    private fun retryOrFail(): Result =
        if (runAttemptCount + 1 >= MAX_ATTEMPTS) Result.failure() else Result.retry()

    companion object {
        const val KEY_GALLERY_ID = "gallery_id"

        /**
         * Progress keys published once the gallery's detail has been fetched.
         *
         * These describe the gallery rather than how far it has got: how many
         * pages are on disk is read from the filesystem by the repository, since
         * that figure is the one that stays correct across a process death.
         */
        const val PROGRESS_PAGE_COUNT = "progress_page_count"
        const val PROGRESS_TITLE = "progress_title"
        const val PROGRESS_THUMBNAIL = "progress_thumbnail"

        /**
         * Pages fetching at once.
         *
         * Two rather than three: the earlier runs that produced `429`s were issuing
         * a burst the CDN read as scraping, and the cost of being throttled -- a
         * quarter of an hour of nothing -- dwarfs the extra half-minute a lower
         * limit costs.
         */
        private const val MAX_CONCURRENT_PAGES = 2

        /**
         * Requests issued per second, averaged.
         *
         * This, not the slot count, is what the CDN actually sees: two slots on a
         * fast connection would still issue ten requests a second. Two per second is
         * roughly the pace of someone paging through a gallery by hand.
         */
        private const val REQUESTS_PER_SECOND = 2

        /**
         * Consecutive page failures that mean the server cannot be reached.
         *
         * High enough that a handful of individually broken pages do not trip it,
         * low enough that a dead route is noticed within seconds rather than after
         * every page in the gallery has been tried and retried.
         */
        private const val UNREACHABLE_THRESHOLD = 5

        /** Attempts per page before it is reported as failed. */
        private const val PAGE_ATTEMPTS = 3

        /** Wait before retrying an ordinary failure. Multiplied by the attempt. */
        private const val BACKOFF_MS = 1_000L

        /** Wait before retrying after a `429`, which asks for more patience. */
        private const val RATE_LIMIT_BACKOFF_MS = 3_000L

        /**
         * Attempts before the coordinator stops retrying.
         *
         * Higher than it looks: WorkManager backs off exponentially (30s, 60s,
         * 120s...), so five attempts spans over an hour of a dropped connection
         * coming back. Giving up after three abandoned the download inside two
         * minutes, which is shorter than a tunnel.
         *
         * Once this budget is spent the gallery is left as a partial download in
         * the downloads screen, where it can be resumed by hand.
         */
        const val MAX_ATTEMPTS = 5

        private const val TAG = "MangaDownload"
    }
}

/** Bytes on disk for one gallery, used when writing the metadata. */
fun DownloadPaths.galleryBytes(galleryId: Long): Long {
    val dir: File = galleryDir(galleryId)
    if (!dir.exists()) return 0L
    return dir.walkTopDown()
        .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".tmp") }
        .sumOf { it.length() }
}

/**
 * True when a request never got an answer because the route was not there.
 *
 * These are the failures a proxy going away produces, and they are worth telling
 * apart from a bad response: a refused connection or an unresolvable host will
 * not fix itself between two attempts a second apart, so retrying wastes time that
 * the caller could spend noticing the whole server is unreachable.
 *
 * An HTTP status is *not* one of these -- the server answered, so it is reachable,
 * and a 5xx or a 429 deserves the ordinary retry with backoff.
 *
 * Takes [Throwable] rather than [IOException] because the repository hands
 * failures back wrapped in an `ApiException.Network`.
 */
internal fun Throwable.isConnectivityFailure(): Boolean = when (this) {
    is java.net.UnknownHostException,
    is java.net.ConnectException,
    is java.net.NoRouteToHostException,
    is java.net.SocketTimeoutException,
    is java.net.SocketException,
    is javax.net.ssl.SSLException,
    -> true

    // The transport layer wraps the cause, and the repository wraps that again.
    is com.example.nhentai.data.remote.ApiException.Network ->
        cause?.isConnectivityFailure() ?: true

    else -> cause?.let { it != this && it.isConnectivityFailure() } ?: false
}
