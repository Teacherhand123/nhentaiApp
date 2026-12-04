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
 * A real card reserves its box from the server-provided thumbnail ratio
 * (`Gallery.heightToWidthRatio`), clamped to 0.5..1.8. The skeleton has no such
 * data -- that is the entire reason it is on screen -- so it uses one ratio for
 * every cell.
 *
 * [SKELETON_CARD_RATIO] is the value `Gallery.heightToWidthRatio` falls back to
 * when it has no dimensions, rather than a number invented here: that fallback
 * already encodes "a typical thumbnail". Covers on this site are portrait and their
 * sizes cluster tightly around it, so in practice a card barely moves when it
 * replaces a block. A gallery of spread pages would be less close, and that is
 * accepted -- a per-card shape cannot be guessed, and guessing differently per cell
 * would be no more accurate.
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
                // `aspectRatio` wants width/height, while SKELETON_CARD_RATIO is
                // height/width -- the same inversion `Gallery.heightToWidthRatio`
                // documents. Written as a division so the conversion stays visible
                // rather than looking like a stray magic number.
                .aspectRatio(1f / SKELETON_CARD_RATIO)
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
 * Height over width, matching `Gallery.heightToWidthRatio`'s fallback.
 *
 * Not a constant chosen for looks: it is what the domain model returns when it has
 * no dimensions, which is exactly the skeleton's situation. Kept as a literal
 * because that fallback is a private default inside a `get` -- if it changes there,
 * this should change with it, and that comment is the only link between them.
 */
private const val SKELETON_CARD_RATIO = 1.4f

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
 * Not imported from `HomeViewModel`: this is used by three screens and must not
 * depend on one of their view models. That also means the other two may ask for a
 * different page size -- the skeleton is then an upper bound rather than an exact
 * match, which is the harmless direction to be wrong in.
 */
private const val SKELETON_CARD_COUNT = 60
