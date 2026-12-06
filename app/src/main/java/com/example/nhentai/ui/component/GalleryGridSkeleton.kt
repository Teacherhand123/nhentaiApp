package com.example.nhentai.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Placeholder cells for a gallery grid that is still loading.
 *
 * # Why this extends a grid rather than being one
 *
 * An earlier version was a `@Composable` that drew its own `LazyVerticalGrid`, and
 * the screens selected between it and the real grid with a `when` branch. That
 * looked equivalent and was not: the two branches held two different grids, so
 * swapping branches destroyed one and built the other, and a freshly built
 * `LazyVerticalGrid` measures at zero height for its first frame before settling.
 * On screen that read as the whole grid sliding up and then dropping back into
 * place at the exact moment the data arrived -- the jump this was meant to avoid,
 * caused by the skeleton itself.
 *
 * Contributing to the caller's grid instead means the grid is never destroyed. Only
 * the cells change, so the scroll position, the measurements and the padding all
 * survive the swap with nothing to re-derive.
 *
 * # Why the cells are all the same shape
 *
 * Every cell is the size the card will be, because both read
 * [GalleryGridDefaults.COVER_RATIO]. That is not an approximation and it did not
 * used to hold: the card sized itself from the gallery's own thumbnail, so a
 * landscape cover drew a cell little more than half as tall as the block that had
 * been standing in for it -- which meant a visible reflow at exactly the moment the
 * skeleton was meant to prevent one.
 */
fun LazyGridScope.gallerySkeletonItems(count: Int = SKELETON_CARD_COUNT) {
    items(count = count) {
        GalleryCardSkeleton()
    }
}

/**
 * One placeholder cell, shaped like `GalleryCard`.
 *
 * The structure is the real one: an image box with the thumbnail's proportions, and
 * below it the padding and the two title lines the card draws. Nothing is drawn
 * *inside* the image box -- a card's overlays (page count, download size) are
 * information the skeleton does not have, and grey pills where numbers belong would
 * suggest a card that is ready when it is not.
 *
 * The title area reproduces the card's own geometry rather than approximating it:
 * the same 6dp gap, the same 2dp side padding, and two 12dp lines where `bodySmall`
 * wraps to two. A cell that is taller or shorter than a card makes every row below
 * it shift at the swap, which is the jump this is here to prevent.
 */
@Composable
private fun GalleryCardSkeleton() {
    val block = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // `aspectRatio` wants width/height, while COVER_RATIO is height/width
                // -- the same inversion `Gallery.heightToWidthRatio` documents. Written
                // as a division so the conversion stays visible rather than looking
                // like a stray magic number.
                .aspectRatio(1f / GalleryGridDefaults.COVER_RATIO)
                .clip(RoundedCornerShape(12.dp))
                .background(block),
        )

        // Matches `GalleryCard`'s `Spacer`-free `Row(padding(top = 6.dp, ...))`.
        Spacer(Modifier.height(6.dp))

        Column(modifier = Modifier.padding(start = 2.dp, end = 2.dp)) {
            // Two lines, the second shorter: `GalleryCard` draws the title at
            // `bodySmall` with `maxLines = 2`, and a single bar would promise a
            // one-line title that most of them are not.
            SkeletonBlock(width = 96.dp, height = 12.dp, color = block)
            Spacer(Modifier.height(4.dp))
            SkeletonBlock(width = 60.dp, height = 12.dp, color = block)
        }
    }
}

/**
 * Blocks drawn before the real cards replace them.
 *
 * One full page: sixty, which is what the feed asks for per request
 * (`HomeViewModel.PAGE_SIZE`, not the API's own 25 default). Drawing exactly the
 * number that will arrive is normally impossible -- the page size is a server
 * decision -- but here it is a constant this app chose, so the skeleton is not
 * guessing: when the real grid replaces it, the blocks end where the cards do.
 *
 * Drawing a full page rather than a screenful is also what makes the grid
 * scrollable during the wait. Sixty at two columns is thirty rows, far more than any
 * screen, so there is genuinely something to scroll to.
 *
 * Not imported from `HomeViewModel`: this is used by several screens and must not
 * depend on one of their view models. That also means the others may ask for a
 * different page size -- the skeleton is then an upper bound rather than an exact
 * match, which is the harmless direction to be wrong in.
 */
private const val SKELETON_CARD_COUNT = GalleryGridDefaults.SKELETON_CARD_COUNT
