package com.example.nhentai.ui.feature.detail

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail

/**
 * State of the gallery detail screen.
 *
 * The tags are read from [GalleryDetail.tags], not from a separate map: the
 * detail endpoint returns them as full objects when `include` asks for them, so
 * there is no second lookup to wait for. This used to carry a `Map<Long, Tag>`
 * because the payload was thought to hold only `tag_ids`, which is true of a
 * *list* response and not of a detail one -- the map was written once and read
 * by nothing.
 */
data class DetailUiState(
    val isLoading: Boolean = true,
    val detail: GalleryDetail? = null,
    val related: List<Gallery> = emptyList(),
    val error: ApiException? = null,
    /** Preferred display language for the title. */
    val showJapaneseTitle: Boolean = false,
    /** True while a favorite request is in flight, so the button can be disabled. */
    val isFavoriteUpdating: Boolean = false,
    /** Whether the current credential can perform write actions. */
    val isSignedIn: Boolean = false,
    /**
     * True once every page of this gallery is on disk.
     *
     * Drives the download button's icon. Read from the filesystem rather than a
     * database, so it stays right if the folder was deleted behind the app's back.
     */
    val isDownloaded: Boolean = false,
    /** True while the download is being queued, so the button can show progress. */
    val isDownloadStarting: Boolean = false,
    /**
     * True when this screen was opened from the downloads tab.
     *
     * Travels with the reader entry point: the reader reads the saved pages for
     * these, and streams from the CDN for every other entry point.
     */
    val isOffline: Boolean = false,
    /**
     * The page the reader would open at, or null when this gallery was never
     * opened before.
     *
     * Drives the Read button's label: a number to continue from, a check once the
     * gallery has been finished, and an icon for a first read.
     */
    val resumePage: Int? = null,
    /** True when [resumePage] is the last page, so the button can say "done". */
    val isFinished: Boolean = false,
    /**
     * The lowest-numbered page file on disk, used as the cover when reading offline.
     *
     * Null when the gallery is not downloaded, or when it is but no page has landed
     * yet. Drawn instead of [GalleryDetail.coverUrl], which is blank for a gallery
     * built from metadata alone -- and which would be a network fetch anyway, on the
     * one screen whose whole point is working without one.
     *
     * The same file the downloads grid uses for its card, so a gallery looks the
     * same before and after being opened.
     */
    val coverFile: java.io.File? = null,
    /**
     * Page number to the file backing it, for a gallery opened from the downloads
     * tab. Empty when the gallery is being streamed.
     *
     * The preview strip draws from these so it works with the radio off, and so a
     * page looks the same in the strip as it will in the reader -- both resolve a
     * page to a file the same way, and that rule belongs here rather than in a
     * composable.
     */
    val pageFiles: Map<Int, java.io.File> = emptyMap(),
) {
    val isFavorited: Boolean
        get() = detail?.isFavorited == true

    val displayTitle: String
        get() {
            val d = detail ?: return ""
            return if (showJapaneseTitle) {
                d.japaneseTitle?.takeIf { it.isNotBlank() } ?: d.title
            } else {
                d.title
            }
        }

    val canToggleJapaneseTitle: Boolean
        get() = !detail?.japaneseTitle.isNullOrBlank()

    /** Thumbnail strip for the reader entry point; empty when pages are absent. */
    val hasPages: Boolean
        get() = detail?.pages?.isNotEmpty() == true
}

/** One-shot events that must not be replayed on recomposition. */
sealed interface DetailEffect {
    data class ShowMessage(val message: DetailMessage) : DetailEffect
    /**
     * @param offline true when this screen was opened from the downloads tab, so
     *   the reader reads the saved pages instead of streaming from the CDN.
     */
    data class OpenReader(
        val galleryId: Long,
        val page: Int,
        val offline: Boolean,
    ) : DetailEffect
}

/**
 * The notice the detail screen shows over the button that produced it.
 *
 * A case per outcome rather than a finished sentence. The wording has to follow
 * the selected language, and a view model cannot resolve a string resource -- so
 * it names the outcome and the screen renders it.
 *
 * [FromError] is the one that still wraps the underlying [com.example.nhentai.data.remote.ApiException]:
 * its `message` is a server-authored sentence about a case this screen has nothing
 * more specific to say about (a blacklisted gallery, say), and the error view uses
 * the same source.
 */
sealed interface DetailMessage {
    data object SignInRequired : DetailMessage
    data object FavoriteUnauthorized : DetailMessage
    data object FavoriteRateLimited : DetailMessage
    data object FavoriteGeneric : DetailMessage
    data class FromError(val error: com.example.nhentai.data.remote.ApiException) : DetailMessage
    data object DownloadUnreachable : DetailMessage
    data object DownloadGeneric : DetailMessage
}
