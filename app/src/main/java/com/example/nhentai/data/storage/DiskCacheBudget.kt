package com.example.nhentai.data.storage

import android.content.Context
import com.example.nhentai.data.preferences.StorageLimit
import java.io.File

/**
 * Identifies which rule currently determines the effective image disk-cache cap.
 */
enum class DiskCacheConstraintSource {
    /** Capped by the user's selected storage limit tier (100% up to 1 GB, 50% for 2 GB+). */
    ConfiguredStorageLimit,

    /** Capped by the built-in 6 GB safety ceiling in Unlimited mode. */
    UnlimitedCeiling,

    /** Capped by the remaining storage quota after subtracting downloaded galleries. */
    RemainingStorageQuota,

    /** Clamped to the 128 MB minimum cache floor because downloads use almost all quota. */
    MinimumFloor,

    /** Capped at 3% of the device data partition's total capacity. */
    DeviceTotalSpace,

    /** Capped at 25% of currently available device storage above existing cache. */
    DeviceFreeSpace,
}

/**
 * Resolved disk-cache cap and breakdown of the candidate limits that produced it.
 */
data class DiskCacheBudget(
    val effectiveMaxBytes: Long,
    val constraintSource: DiskCacheConstraintSource,
    val budgetCapBytes: Long,
    val totalSpaceCapBytes: Long,
    val freeSpaceCapBytes: Long,
)

/**
 * Single source of truth for computing Coil's disk-cache cap and its binding constraint.
 *
 * Used both at application startup when constructing Coil's [coil3.disk.DiskCache] and
 * in Storage Settings so the UI reflects the exact same rule set.
 */
object DiskCacheBudgetResolver {
    const val MIB = 1024L * 1024L

    /** Up to 3% of the device data partition (~6.5 GiB on a 256 GB phone). */
    const val DISK_CACHE_FRACTION = 0.03

    /** Never consume more than 25% of currently free storage on top of existing cache. */
    const val FREE_SPACE_FRACTION = 0.25

    const val MIN_DISK_CACHE_BYTES = 128L * MIB
    const val BASE_TIER_CACHE_CEILING_BYTES = 1024L * MIB
    const val UNLIMITED_DISK_CACHE_BYTES = 6L * 1024L * MIB
    const val IMAGE_CACHE_DIR = "image_cache"

    fun cacheDir(context: Context): File = File(context.cacheDir, IMAGE_CACHE_DIR)

    /**
     * Scales the maximum disk cache ceiling proportionally for larger [StorageLimit]
     * tiers: small tiers (<= 1 GiB) can use up to 100% of their quota when no
     * downloads exist, while larger tiers (2 GiB..10 GiB) scale at 50% of the
     * configured quota (1 GiB..5 GiB) so downloads and cache share headroom evenly.
     */
    fun tierDiskCacheCeilingBytes(limitBytes: Long): Long =
        maxOf(BASE_TIER_CACHE_CEILING_BYTES, limitBytes / 2L)

    /**
     * Resolves the disk-cache budget against [cacheDirFile]'s partition stats.
     *
     * Pass [existingCacheBytes] when already known (for example from Coil's O(1)
     * `DiskCache.size` journal) to avoid walking the cache directory on disk.
     */
    fun resolve(
        configuredLimit: StorageLimit,
        downloadedBytes: Long,
        cacheDirFile: File,
        existingCacheBytes: Long? = null,
    ): DiskCacheBudget {
        val effectiveDownloadedBytes = if (configuredLimit.isUnlimited) 0L else downloadedBytes.coerceAtLeast(0L)
        val parentDir = cacheDirFile.parentFile
        val totalDiskBytes = runCatching { parentDir?.totalSpace }.getOrNull()?.takeIf { it > 0L } ?: 0L
        val usableDiskBytes = runCatching { parentDir?.usableSpace }.getOrNull()?.takeIf { it > 0L } ?: 0L
        val currentCacheBytes = if (usableDiskBytes > 0L) {
            existingCacheBytes?.coerceAtLeast(0L) ?: existingDirectoryBytes(cacheDirFile)
        } else {
            0L
        }

        return resolve(
            configuredLimit = configuredLimit,
            downloadedBytes = effectiveDownloadedBytes,
            existingCacheBytes = currentCacheBytes,
            totalDiskBytes = totalDiskBytes,
            usableDiskBytes = usableDiskBytes,
        )
    }

    fun resolve(
        configuredLimit: StorageLimit,
        downloadedBytes: Long,
        existingCacheBytes: Long,
        totalDiskBytes: Long,
        usableDiskBytes: Long,
    ): DiskCacheBudget {
        val safeDownloadedBytes = if (configuredLimit.isUnlimited) 0L else downloadedBytes.coerceAtLeast(0L)
        val tierCeiling = if (configuredLimit.isUnlimited) {
            UNLIMITED_DISK_CACHE_BYTES
        } else {
            tierDiskCacheCeilingBytes(configuredLimit.bytes)
        }
        val remainingBudget = if (configuredLimit.isUnlimited) {
            UNLIMITED_DISK_CACHE_BYTES
        } else {
            (configuredLimit.bytes - safeDownloadedBytes).coerceAtLeast(0L)
        }
        val budgetCap = if (configuredLimit.isUnlimited) {
            UNLIMITED_DISK_CACHE_BYTES
        } else {
            remainingBudget.coerceIn(MIN_DISK_CACHE_BYTES, tierCeiling)
        }

        val totalSpaceCap = if (totalDiskBytes > 0L) {
            (totalDiskBytes * DISK_CACHE_FRACTION).toLong().coerceAtLeast(MIN_DISK_CACHE_BYTES)
        } else {
            Long.MAX_VALUE
        }

        val freeSpaceCap = if (usableDiskBytes > 0L) {
            (existingCacheBytes.coerceAtLeast(0L) + (usableDiskBytes * FREE_SPACE_FRACTION).toLong())
                .coerceAtLeast(MIN_DISK_CACHE_BYTES)
        } else {
            Long.MAX_VALUE
        }

        val effectiveMaxBytes = minOf(budgetCap, totalSpaceCap, freeSpaceCap)

        val constraintSource = when {
            freeSpaceCap < budgetCap && freeSpaceCap <= totalSpaceCap ->
                DiskCacheConstraintSource.DeviceFreeSpace

            totalSpaceCap < budgetCap ->
                DiskCacheConstraintSource.DeviceTotalSpace

            configuredLimit.isUnlimited ->
                DiskCacheConstraintSource.UnlimitedCeiling

            remainingBudget < MIN_DISK_CACHE_BYTES ->
                DiskCacheConstraintSource.MinimumFloor

            safeDownloadedBytes > 0L && remainingBudget < tierCeiling ->
                DiskCacheConstraintSource.RemainingStorageQuota

            else ->
                DiskCacheConstraintSource.ConfiguredStorageLimit
        }

        return DiskCacheBudget(
            effectiveMaxBytes = effectiveMaxBytes,
            constraintSource = constraintSource,
            budgetCapBytes = budgetCap,
            totalSpaceCapBytes = totalSpaceCap,
            freeSpaceCapBytes = freeSpaceCap,
        )
    }

    private fun existingDirectoryBytes(dir: File): Long {
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return 0L
        var total = 0L
        for (child in children) {
            total += if (child.isDirectory) existingDirectoryBytes(child) else child.length()
        }
        return total
    }
}
