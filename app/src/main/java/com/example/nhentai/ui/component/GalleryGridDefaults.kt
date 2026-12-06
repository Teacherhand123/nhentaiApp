package com.example.nhentai.ui.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The geometry every gallery grid in this app shares.
 *
 * # Why this exists
 *
 * Four screens draw the same grid -- the feed, search results, favourites and
 * downloads -- and each carried its own copy of "two columns, 12dp of gutter, a card
 * 1.4 times as tall as it is wide". Copies drift, and the drift is invisible in
 * review because every file looks right on its own.
 *
 * It showed up as a report that the search grid's cards were a different height from
 * the feed's. Two separate causes were behind it, and both were the same mistake made
 * twice:
 *
 *  - the card sized itself from `Gallery.heightToWidthRatio`, so a landscape
 *    thumbnail (`250x188`, which `/search` returns routinely) collapsed its cell to
 *    just over half the height of its neighbour -- and the feed only looked right
 *    because the newest-first listing happened to be all portrait that day;
 *  - the skeleton had its own `1.4` literal, so a placeholder was a different size
 *    from the card that replaced it whenever the data disagreed with that guess.
 *
 * With one [COVER_RATIO] used by the card, the skeleton and every grid, a cell is a
 * fixed size no matter what the API sends or which screen is drawing it.
 */
object GalleryGridDefaults {

    /** Two columns, everywhere. A phone holds two cards of a readable width. */
    const val COLUMNS = 2

    /**
     * Gutter between cells, *and* the grid's own side margin.
     *
     * The same number for both, which is what lines a card's left edge up with the
     * floating buttons above it.
     */
    val Spacing: Dp = 12.dp

    /**
     * Height over width of every card's cover box.
     *
     * The site's own thumbnail shape (`250x353`), and the value
     * `Gallery.heightToWidthRatio` falls back to when it has no dimensions. Fixed
     * rather than per-gallery: a row has to be one height for the grid to be
     * scannable, and `ContentScale.Crop` already knows how to centre a cover of any
     * shape inside a box.
     */
    const val COVER_RATIO = 1.4f

    /**
     * Cells the skeleton draws before the real cards replace them.
     *
     * One page of the feed (`HomeViewModel.PAGE_SIZE`), so the blocks end where the
     * cards do. Not imported from that view model: the skeleton is shared by several
     * screens and must not depend on one of their view models.
     */
    const val SKELETON_CARD_COUNT = 60
}
