package com.example.nhentai.ui.feature.detail

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.Tag

/**
 * State of the gallery detail screen.
 *
 * [detail] and [tags] are separate because the detail payload only carries
 * `tag_ids`; the names arrive from a second, batched request. Rendering the
 * page as soon as [detail] lands keeps the screen responsive on slow networks.
 */
data class DetailUiState(
    val isLoading: Boolean = true,
    val detail: GalleryDetail? = null,
    /** Resolved tags keyed by id; empty while the batch lookup runs. */
    val tags: Map<Long, Tag> = emptyMap(),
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
    data class ShowMessage(val message: String) : DetailEffect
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
