package com.example.nhentai.ui.feature.reader

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.GalleryPage

/**
 * State of the full-screen reader.
 *
 * [pages] is the whole page list, held as metadata only — the bitmaps are owned
 * by Coil and bounded by its cache, so a ten-thousand-page gallery costs a few
 * hundred kilobytes here rather than gigabytes.
 */
data class ReaderUiState(
    val isLoading: Boolean = true,
    /** 0-based index of the page currently shown. */
    val currentIndex: Int = 0,
    val pages: List<GalleryPage> = emptyList(),
    val galleryTitle: String = "",
    val error: ApiException? = null,
    /**
     * When true the system bars are hidden and the chrome overlay is gone, leaving
     * only artwork. Toggled by tapping the image.
     */
    val isImmersive: Boolean = false,
) {
    val pageCount: Int get() = pages.size
    val hasPages: Boolean get() = pages.isNotEmpty()

    /** 1-based page number for display. */
    val currentPageNumber: Int get() = (currentIndex + 1).coerceAtMost(pageCount)

    val canGoPrevious: Boolean get() = currentIndex > 0
    val canGoNext: Boolean get() = currentIndex < pageCount - 1

    /** Human-readable indicator, e.g. "12 / 180". */
    val pageLabel: String
        get() = if (hasPages) "$currentPageNumber / $pageCount" else ""
}

/** One-shot events that must not replay on recomposition. */
sealed interface ReaderEffect {
    data class ShowMessage(val message: String) : ReaderEffect
}
