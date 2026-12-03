package com.example.nhentai.domain.repository

import com.example.nhentai.domain.model.CdnConfig
import kotlinx.coroutines.flow.StateFlow

/**
 * Provides the CDN host list.
 *
 * Image URLs cannot be built before this resolves, so the implementation keeps
 * a [StateFlow] of the last known config and falls back to a sane default while
 * the first request is in flight.
 *
 * # What used to be here
 *
 * `announcement` and `observeReady`. `GET /config` also returns a site-wide
 * announcement, and both were parsed and exposed; nothing ever displayed either.
 * The announcement is not a thing this app can show -- there is no surface for a
 * server-pushed message -- and readiness was only ever consumed by a caller that
 * does not exist, because [cdnConfig] is seeded with a usable fallback and so needs
 * no gate. Keeping them meant a `/config` parse that populated a flow nobody read,
 * and an interface that promised a feature the UI never had.
 */
interface ConfigRepository {

    /** Last known CDN config; immediately available, updated after [refresh]. */
    val cdnConfig: StateFlow<CdnConfig>

    /** Fetches `GET /config` and updates [cdnConfig]. */
    suspend fun refresh(): Result<CdnConfig>
}
