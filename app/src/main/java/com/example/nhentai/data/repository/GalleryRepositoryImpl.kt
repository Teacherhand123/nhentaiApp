package com.example.nhentai.data.repository

import com.example.nhentai.data.mapper.toDomain
import com.example.nhentai.data.remote.DownloadFormat
import com.example.nhentai.data.remote.NhentaiApi
import com.example.nhentai.data.remote.apiCall
import com.example.nhentai.data.remote.dto.AutocompleteRequestDto
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.Paged
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind
import com.example.nhentai.domain.repository.GalleryRepository
import com.example.nhentai.domain.repository.GallerySortOrder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default [GalleryRepository].
 *
 * Responsibilities beyond plain forwarding:
 * - resolves every image URL through [ImageUrlBuilderProvider] (which tracks `/config`)
 * - chunks `GET /tags/ids` to the 100-id server limit
 * - keeps favourites consistent by always returning the server's new state
 */
@Singleton
class GalleryRepositoryImpl @Inject constructor(
    private val api: NhentaiApi,
    private val imageUrlBuilderProvider: ImageUrlBuilderProvider,
) : GalleryRepository {

    private fun images() = imageUrlBuilderProvider.current()

    /**
     * The newest-first listing.
     *
     * `sort` is accepted and then ignored, and the parameter stays on the
     * interface only so callers can pass the feed filter through without caring
     * which branch they took. `GET /api/v2/galleries` does **not** honour it: the
     * request goes through with `?sort=popular-today` and the server answers with
     * the same id-descending list as a request with no `sort` at all -- verified
     * against the live API, and against `/search`, which does rank the identical
     * `sort` values by favourites. Anything that needs an order other than newest
     * must go through `/search`.
     */
    override suspend fun getLatestGalleries(
        page: Int,
        sort: GallerySortOrder,
        perPage: Int,
    ): Result<Paged<Gallery>> =
        apiCall { api.getAllGalleries(page = page, perPage = perPage) }
            .map { it.toDomain(page) { dto -> dto.toDomain(images()) } }

    override suspend fun getPopularGalleries(): Result<List<Gallery>> =
        apiCall { api.getPopularGalleries() }
            .map { list -> list.map { it.toDomain(images()) } }

    override suspend fun getGalleriesByTag(
        tagId: Long,
        page: Int,
        sort: GallerySortOrder,
        perPage: Int,
    ): Result<Paged<Gallery>> = apiCall {
        api.getGalleriesByTag(
            tagId = tagId,
            sort = sort.apiValue,
            page = page,
            perPage = perPage,
        )
    }.map { it.toDomain(page) { dto -> dto.toDomain(images()) } }

    /**
     * Short-lived detail cache.
     *
     * The detail screen and the reader both need the same payload — the reader
     * needs `pages[]`, the detail screen needs everything else — and they are
     * always opened one after the other. Without this the reader issued a second
     * identical request immediately after the detail screen's, which doubled the
     * per-endpoint rate-limit cost of simply opening a gallery.
     *
     * Time-bounded rather than invalidated explicitly: the favourite flag changes
     * when the user taps the heart, and a stale value would be wrong. Two minutes
     * is long enough to cover detail → reader navigation and short enough that a
     * stale favourite flag cannot survive a realistic session.
     */
    private val detailCache = object : LinkedHashMap<Long, CacheEntry>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CacheEntry>): Boolean =
            size > CACHE_CAPACITY
    }

    private data class CacheEntry(val value: GalleryDetail, val fetchedAt: Long)

    override suspend fun getGalleryDetail(galleryId: Long): Result<GalleryDetail> {
        val now = System.currentTimeMillis()
        synchronized(detailCache) {
            detailCache[galleryId]
                ?.takeIf { now - it.fetchedAt < CACHE_TTL_MS }
                ?.let { return Result.success(it.value) }
        }

        return apiCall { api.getGallery(galleryId = galleryId) }
            .map { dto ->
                dto.toDomain(images()).also { detail ->
                    synchronized(detailCache) {
                        detailCache[galleryId] = CacheEntry(detail, System.currentTimeMillis())
                    }
                }
            }
    }

    /** Drops a cached detail, e.g. after the favourite flag is changed. */
    private fun invalidateDetail(galleryId: Long) {
        synchronized(detailCache) { detailCache.remove(galleryId) }
    }

    override suspend fun getRelatedGalleries(galleryId: Long): Result<List<Gallery>> =
        apiCall { api.getRelatedGalleries(galleryId) }
            .map { list -> list.map { it.toDomain(images()) } }

    override suspend fun search(
        query: String,
        sort: GallerySortOrder,
        page: Int,
    ): Result<Paged<Gallery>> = apiCall {
        api.search(query = query, sort = sort.apiValue, page = page)
    }.map { it.toDomain(page) { dto -> dto.toDomain(images()) } }

    override suspend fun getRandomGalleryId(): Result<String> =
        apiCall { api.getRandomGallery() }
            .mapCatching { payload ->
                payload["id"] ?: payload["gallery_id"] ?: payload.values.first()
            }

    // region tags

    override suspend fun resolveTags(tagIds: Collection<Long>): Result<Map<Long, Tag>> {
        if (tagIds.isEmpty()) return Result.success(emptyMap())
        val unique = tagIds.distinct()

        return apiCall {
            // A gallery can carry far more than 100 tags, and the server rejects
            // anything above MAX_TAG_IDS_PER_REQUEST, so fan out in chunks.
            val chunks = unique.chunked(NhentaiApi.MAX_TAG_IDS_PER_REQUEST)
            coroutineScope {
                chunks
                    .map { chunk -> async { api.getTagsByIds(chunk.joinToString(",")) } }
                    .awaitAll()
            }.flatten()
        }.map { dtos -> dtos.associate { it.id to it.toDomain() } }
    }

    override suspend fun getTagsByType(
        kind: TagKind,
        page: Int,
        perPage: Int,
    ): Result<Paged<Tag>> = apiCall {
        api.getTagsByType(tagType = kind.apiValue, page = page, perPage = perPage)
    }.map { it.toDomain(page) { dto -> dto.toDomain() } }

    override suspend fun suggestTags(
        query: String,
        type: TagKind?,
        limit: Int,
    ): Result<List<Tag>> = apiCall {
        api.searchTags(
            AutocompleteRequestDto(
                query = query,
                // `UNKNOWN` has no namespace the server knows, so sending it would
                // filter everything out rather than fall back to "any kind".
                type = type?.takeIf { it != TagKind.UNKNOWN }?.apiValue,
                limit = limit,
            ),
        )
    }.map { list -> list.map { it.toDomain() } }

    // endregion

    // region favourites

    override suspend fun getFavorites(query: String?, page: Int): Result<Paged<Gallery>> =
        apiCall { api.getFavorites(q = query, page = page) }
            .map { it.toDomain(page) { dto -> dto.toDomain(images()) } }

    override suspend fun isFavorited(galleryId: Long): Result<Boolean> =
        apiCall { api.getFavoriteStatus(galleryId) }.map { it.favorited }

    override suspend fun setFavorite(galleryId: Long, favorite: Boolean): Result<Boolean> =
        apiCall {
            if (favorite) api.addFavorite(galleryId) else api.removeFavorite(galleryId)
        }.map { it.favorited }
            // The cached detail still carries the old `isFavorited`; drop it so the
            // next read reflects what just happened.
            .also { invalidateDetail(galleryId) }

    // endregion

    override suspend fun getDownloadUrl(
        galleryId: Long,
        format: DownloadFormat,
    ): Result<String> = apiCall {
        api.getDownloadUrl(galleryId = galleryId, format = format.value)
    }.map { it.url }

    private companion object {
        /** Covers detail → reader navigation without letting a stale flag linger. */
        const val CACHE_TTL_MS = 2 * 60 * 1000L

        /** Enough for the screen behind plus a couple of back-stack entries. */
        const val CACHE_CAPACITY = 4
    }
}
