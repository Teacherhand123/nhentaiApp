package com.example.nhentai.domain.repository

import com.example.nhentai.data.remote.DownloadFormat
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.Paged
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind

/**
 * Read/write access to galleries, tags and favourites.
 *
 * Every method returns [Result] rather than throwing: callers render
 * [com.example.nhentai.data.remote.ApiException] variants to decide between
 * "no network", "rate limited, retry in 12s" and "not found".
 */
interface GalleryRepository {

    /**
     * The whole catalogue, 1-based [page], ordered by [sort].
     *
     * This is the unfiltered feed, which is still a listing the user can order.
     * `sort` was missing from this signature while the feed filter's sort row was
     * being ignored here, so a feed set to "popular today" with no other filter
     * came back newest-first. Every caller that orders a listing must pass it.
     */
    suspend fun getLatestGalleries(
        page: Int,
        sort: GallerySortOrder = GallerySortOrder.DATE,
        perPage: Int = DEFAULT_PER_PAGE,
    ): Result<Paged<Gallery>>

    /** Today's popular galleries (server caps this at 8 requests/min). */
    suspend fun getPopularGalleries(): Result<List<Gallery>>

    /** Galleries carrying [tagId]. */
    suspend fun getGalleriesByTag(
        tagId: Long,
        page: Int,
        sort: GallerySortOrder = GallerySortOrder.DATE,
        perPage: Int = DEFAULT_PER_PAGE,
    ): Result<Paged<Gallery>>

    /** Full detail, including the reader page list. */
    suspend fun getGalleryDetail(galleryId: Long): Result<GalleryDetail>

    /** Galleries similar to [galleryId]. */
    suspend fun getRelatedGalleries(galleryId: Long): Result<List<Gallery>>

    /** Free-form search; supports nhentai's query syntax. */
    suspend fun search(
        query: String,
        sort: GallerySortOrder = GallerySortOrder.DATE,
        page: Int = 1,
    ): Result<Paged<Gallery>>

    /** A random gallery id. */
    suspend fun getRandomGalleryId(): Result<String>

    // region tags

    /** Resolves tag ids to tags, splitting the request into chunks of 100. */
    suspend fun resolveTags(tagIds: Collection<Long>): Result<Map<Long, Tag>>

    /** Tags of one kind, paginated. */
    suspend fun getTagsByType(
        kind: TagKind,
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
    ): Result<Paged<Tag>>

    // endregion

    // region favourites

    /** The current user's favourites. Requires authentication. */
    suspend fun getFavorites(query: String? = null, page: Int = 1): Result<Paged<Gallery>>

    suspend fun isFavorited(galleryId: Long): Result<Boolean>

    /** Sets the favourite state and returns the new value. */
    suspend fun setFavorite(galleryId: Long, favorite: Boolean): Result<Boolean>

    // endregion

    /** Asks the server for a short-lived archive URL. Requires authentication. */
    suspend fun getDownloadUrl(
        galleryId: Long,
        format: DownloadFormat = DownloadFormat.ZIP,
    ): Result<String>

    companion object {
        const val DEFAULT_PER_PAGE = 25
    }
}

/** Sort order for gallery listings. */
enum class GallerySortOrder(val apiValue: String) {
    DATE("date"),
    POPULAR("popular"),
    POPULAR_TODAY("popular-today"),
    POPULAR_WEEK("popular-week"),
    POPULAR_MONTH("popular-month"),
}
