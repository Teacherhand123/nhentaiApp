package com.example.nhentai.ui.component

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The floating chrome pill.
 *
 * One definition shared by every floating control -- the Latest/Popular switch,
 * the page bar, the search field and its sort row -- so they read as one family
 * rather than as several components that happen to be near each other. Anything
 * that changes here changes everywhere, which is the point.
 *
 * The corner radius is [CircleShape] rather than a fixed dp: a circle follows the
 * measured height, so the ends stay fully rounded whether the contents are a 36dp
 * chip row or a 56dp button row.
 */
@Composable
fun FloatingPill(
    modifier: Modifier = Modifier,
    /**
     * Reports the height including any margin applied outside the surface.
     *
     * Callers that need to reserve space for the pill use this instead of a
     * constant; a hard-coded height goes stale the moment a Material component's
     * own metrics change.
     */
    onHeightChanged: (Dp) -> Unit = {},
    /**
     * Surface colour.
     *
     * Almost every pill is the plain translucent surface, which is what the
     * default gives. It is a parameter at all because the search screen's sort
     * chips sit in a row where the selected one has to be visibly *filled* — a
     * row of identical pills with only the text weight changing reads as five
     * buttons that happen to be near each other rather than as a selection.
     */
    color: Color = MaterialTheme.colorScheme.surface.copy(alpha = SURFACE_ALPHA),
    /** Applied inside the pill, wrapping the content. */
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current

    Surface(
        modifier = modifier.onSizeChanged { size ->
            onHeightChanged(with(density) { size.height.toDp() })
        },
        shape = CircleShape,
        color = color,
        tonalElevation = TONAL_ELEVATION,
        shadowElevation = SHADOW_ELEVATION,
    ) {
        content()
    }
}

/**
 * Nearly opaque, not fully: a hint of the artwork behind keeps the pill feeling
 * attached to the page rather than pasted on.
 */
private const val SURFACE_ALPHA = 0.94f

private val TONAL_ELEVATION = 3.dp
private val SHADOW_ELEVATION = 6.dp
