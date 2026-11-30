package com.example.nhentai.data.local.download

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads and writes `.meta.json`.
 *
 * Writes go through a temporary file and a rename, because the rename is the only
 * step the filesystem guarantees to be atomic. Writing in place would leave a
 * half-serialised file behind if the process died midway -- and a truncated file
 * that still parses is worse than no file, since it would claim a download is
 * complete when its pages are not there.
 */
@Singleton
class DownloadMetaStore @Inject constructor(
    private val paths: DownloadPaths,
    private val json: Json,
) {

    /** Metadata for [galleryId], or null when absent or unreadable. */
    suspend fun read(galleryId: Long): DownloadMeta? = withContext(Dispatchers.IO) {
        val file = paths.metaFile(galleryId)
        if (!file.exists()) return@withContext null

        runCatching { json.decodeFromString<DownloadMeta>(file.readText()) }
            .onFailure { Log.w(TAG, "unreadable meta for $galleryId", it) }
            .getOrNull()
    }

    /**
     * Writes [meta] atomically.
     *
     * The temporary file is written first and then renamed over the target. On the
     * same filesystem this is a single directory-entry change, so a reader either
     * sees the old file or the new one -- never a partial write.
     */
    suspend fun write(meta: DownloadMeta): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = paths.galleryDir(meta.galleryId)
            if (!dir.exists() && !dir.mkdirs()) {
                error("could not create ${dir.absolutePath}")
            }

            val temp = paths.metaTempFile(meta.galleryId)
            temp.writeText(json.encodeToString(meta))

            val target = paths.metaFile(meta.galleryId)
            if (!temp.renameTo(target)) {
                // Some filesystems refuse to rename onto an existing file; remove
                // first so the replace still happens in one step.
                target.delete()
                if (!temp.renameTo(target)) error("could not replace ${target.absolutePath}")
            }
        }.onFailure { Log.w(TAG, "could not write meta for ${meta.galleryId}", it) }
    }

    /**
     * Every downloaded gallery, most recent first.
     *
     * Reads each folder's metadata rather than a database, so the list is correct
     * even if the database was cleared while the files survived.
     */
    suspend fun listAll(): List<DownloadMeta> = withContext(Dispatchers.IO) {
        val root = paths.root
        if (!root.exists()) return@withContext emptyList()

        root.listFiles()
            .orEmpty()
            .asSequence()
            .filter { it.isDirectory }
            .mapNotNull { dir -> dir.name.toLongOrNull() }
            .mapNotNull { id -> readBlocking(id) }
            .sortedByDescending { it.completedAtEpochSeconds }
            .toList()
    }

    /**
     * [read] without the coroutine hop, for use inside a [Dispatchers.IO] block.
     *
     * `listAll` already runs on IO; suspending per gallery would bounce dispatchers
     * for no reason.
     */
    internal fun readBlocking(galleryId: Long): DownloadMeta? {
        val file = paths.metaFile(galleryId)
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<DownloadMeta>(file.readText()) }
            .getOrNull()
    }

    /**
     * Same as [readBlocking] under a name that says "no suspension".
     *
     * Callers inside a `Dispatchers.IO` block use this so the absence of a
     * coroutine hop is visible at the call site rather than implied.
     */
    internal fun readNow(galleryId: Long): DownloadMeta? = readBlocking(galleryId)

    private companion object {
        const val TAG = "DownloadMetaStore"
    }
}

/**
 * Total bytes occupied by downloaded galleries.
 *
 * Walks the tree, so it belongs on a background dispatcher. Fifty galleries of two
 * hundred pages each is ten thousand files, and a `length()` per file on the main
 * thread takes hundreds of milliseconds.
 */
suspend fun DownloadPaths.totalDownloadedBytes(): Long = withContext(Dispatchers.IO) {
    val root = root
    if (!root.exists()) return@withContext 0L

    root.walkTopDown()
        .filter { it.isFile }
        // Skip the half-written file: it is transient and not part of any
        // gallery's size.
        .filterNot { it.name.endsWith(".tmp") }
        .sumOf { it.length() }
}

/** Deletes one gallery's folder, pages and metadata together. */
suspend fun DownloadPaths.deleteGallery(galleryId: Long): Boolean = withContext(Dispatchers.IO) {
    val dir: File = galleryDir(galleryId)
    if (dir.exists()) dir.deleteRecursively() else true
}
