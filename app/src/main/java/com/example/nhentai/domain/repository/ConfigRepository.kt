package com.example.nhentai.domain.repository

import com.example.nhentai.domain.model.Announcement
import com.example.nhentai.domain.model.CdnConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Provides the CDN host list and the current announcement.
 *
 * Image URLs cannot be built before this resolves, so the implementation keeps
 * a [StateFlow] of the last known config and falls back to a sane default while
 * the first request is in flight.
 */
interface ConfigRepository {

    /** Last known CDN config; immediately available, updated after [refresh]. */
    val cdnConfig: StateFlow<CdnConfig>

    /** Last known announcement, null when the server does not publish one. */
    val announcement: StateFlow<Announcement?>

    /** Fetches `GET /config` and updates the state flows. */
    suspend fun refresh(): Result<CdnConfig>

    /** Emits once the first successful refresh has completed. */
    fun observeReady(): Flow<Boolean>
}
