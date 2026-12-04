package com.example.nhentai.ui.navigation.shared

/**
 * Decode bound, in pixels, for a cover bitmap shown in a grid cell.
 *
 * The API serves 250x354 thumbnails. Decoding above that only allocates pixels
 * that were never in the source, and every extra pixel is permanent memory-cache
 * residency. 320 sits just above the source width so high-density screens stay
 * sharp without inflating each bitmap to ~2 MB.
 *
 * # Why this is not private to the grid any more
 *
 * The detail screen draws the same cover at full display width, and to avoid a
 * blank frame while that decodes it asks for *this exact* request as a
 * placeholder. Coil keys its memory cache on the whole request including the size
 * bound, so the two uses are only interchangeable while they agree on the number.
 * Two private copies would compile, look right, and silently stop matching the
 * first time someone tuned one of them -- reinstating the flash with no obvious
 * cause. One constant removes the possibility.
 */
const val MAX_THUMBNAIL_PX = 320
