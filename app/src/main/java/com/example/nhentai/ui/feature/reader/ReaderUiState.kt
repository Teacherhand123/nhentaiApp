package com.example.nhentai.ui.feature.reader

import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.GalleryPage
import java.io.File

/**
 * One page as the reader will draw it.
 *
 * [source] is whatever Coil should load: a downloaded [File] when the page is on
 * disk, otherwise the network URL. Resolving it once here rather than inside the
 * composable keeps the decision testable and stops every recomposition from
 * touching the filesystem.
 *
 * Everything else is carried over from [GalleryPage] so the reader can reserve a
 * page's slot before its bitmap decodes.
 */
data class ReaderPage(
    val number: Int,
    /** A local [File] when downloaded, otherwise the image URL string. */
    val source: Any,
    val width: Int,
    val height: Int,
) {
    /** True when this page is being read from disk rather than the network. */
    val isLocal: Boolean get() = source is File

    /**
     * Height divided by width, used to reserve the page's slot before it loads.
     *
     * Note this is the inverse of what `Modifier.aspectRatio` takes; see
     * [wordAspectRatio].
     */
    val heightToWidthRatio: Float
        get() = if (width > 0) height.toFloat() / width else 1.4f
}

/**
 * State of the full-screen reader.
 *
 * [pages] is the whole page list, held as metadata only -- the bitmaps are owned
 * by Coil and bounded by its cache, so a ten-thousand-page gallery costs a few
 * hundred kilobytes here rather than gigabytes.
 */
data class ReaderUiState(
    val isLoading: Boolean = true,
    /** 0-based index of the page currently shown. */
    val currentIndex: Int = 0,
    val pages: List<ReaderPage> = emptyList(),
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
