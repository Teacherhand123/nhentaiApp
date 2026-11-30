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
    data class OpenReader(val galleryId: Long, val page: Int) : DetailEffect
}
