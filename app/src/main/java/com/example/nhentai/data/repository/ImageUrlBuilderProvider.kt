package com.example.nhentai.data.repository

import com.example.nhentai.data.remote.ImageUrlBuilder
import com.example.nhentai.domain.repository.ConfigRepository
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches an [ImageUrlBuilder] built from the current CDN config.
 *
 * `GET /config` is public and cheap, but the host list changes rarely, so the
 * builder is memoised and only rebuilt when [invalidate] is called after a
 * successful refresh. Without this, every image URL would re-read the
 * `StateFlow` and re-allocate.
 *
 * The repository reference is [Lazy] because [ConfigRepository]'s implementation
 * depends on this class to invalidate the cache — eager injection would form a
 * dependency cycle.
 */
@Singleton
class ImageUrlBuilderProvider @Inject constructor(
    private val configRepository: Lazy<ConfigRepository>,
) {

    @Volatile
    private var cached: ImageUrlBuilder? = null

    fun current(): ImageUrlBuilder {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: ImageUrlBuilder(configRepository.get().cdnConfig.value).also { cached = it }
        }
    }

    /** Drops the cached builder; call after a successful `/config` refresh. */
    fun invalidate() {
        synchronized(this) { cached = null }
    }
}
