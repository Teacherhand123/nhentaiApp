package com.example.nhentai.ui.feature.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Geometry of the floating controls in Home's top-right corner.
 *
 * Exists so the filter popup can position itself against the buttons without
 * repeating their numbers: the panel has to start below the button row, and it is
 * opened from that row. Two copies of "48dp plus a 10dp gap" is exactly the kind of
 * pair that drifts apart the first time one of them is retuned, and the symptom --
 * a popup slightly overlapping the button that opened it -- reads as a layout bug
 * rather than as a stale constant.
 *
 * Anything that needs to know where the buttons are should read from here.
 */
object HomeChrome {

    /**
     * Diameter of a round button.
     *
     * 48dp is the minimum touch target, and a circle that size in the corner reads
     * as a deliberate control rather than as part of the artwork behind it.
     */
    val ButtonSize: Dp = 48.dp

    /**
     * Air between the status bar and the button row.
     *
     * The button previously sat flush against the status bar's lower edge, which
     * put its top edge right against the scrim's edge -- the two read as one block
     * rather than as a control floating over the artwork.
     */
    val TopOverlap: Dp = 10.dp

    /** Gap between the two round buttons. */
    val ButtonGap: Dp = 10.dp

    /**
     * Distance from the *bottom of the status bar* to the bottom of the button row.
     *
     * The status-bar inset itself is added by the caller, which is the only place
     * that knows the window insets.
     */
    val RowBottomOffset: Dp get() = TopOverlap + ButtonSize
}
