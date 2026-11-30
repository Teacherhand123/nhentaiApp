package com.example.nhentai.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Floating page navigator, shared by any screen that pages explicitly.
 *
 * Kept on screen at all times rather than appended to the end of the grid: a page
 * holds dozens of galleries, so reaching the bottom just to change page would mean
 * a lot of scrolling for a trivial action.
 *
 * Takes plain values rather than a screen's state object so Home and Search can
 * both use it without either owning the shape of the other's UI state.
 *
 * All four buttons stay visible and are disabled when not applicable, so the
 * control never changes width or shifts the page label around.
 */
@Composable
fun PageBar(
    currentPage: Int,
    totalPages: Int,
    isLoading: Boolean,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Reports the bar's full vertical footprint, including its own bottom margin.
     *
     * The content needs this to reserve space so the last row is not hidden behind
     * the bar. Measuring beats a shared constant: a hard-coded height went stale
     * the moment a Material component's own metrics changed.
     */
    onHeightChanged: (Dp) -> Unit = {},
    /**
     * Space below the surface.
     *
     * Exposed because the two callers need different amounts: Home sits the pill
     * directly on the bottom navigation bar, while Search places it against the
     * gesture handle with the bar hidden. Baking one value in made the bar land at
     * a different height than either screen asked for.
     */
    bottomMargin: Dp = 12.dp,
) {
    val density = LocalDensity.current

    // A page change in flight is not "can go anywhere": every button is disabled
    // until the new page arrives, which also stops a double tap spending two
    // requests on the same page.
    val canGoFirst = currentPage > 1 && !isLoading
    val canGoPrevious = currentPage > 1 && !isLoading
    val canGoNext = currentPage < totalPages && !isLoading
    val canGoLast = currentPage < totalPages && !isLoading

    Surface(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, bottom = bottomMargin)
            .onSizeChanged { size ->
                // `onSizeChanged` fires for the padded node, so the reported height
                // is the surface plus its margin — exactly what the content must skip.
                onHeightChanged(with(density) { size.height.toDp() })
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            PageButton(
                icon = Icons.Filled.FirstPage,
                label = "First page",
                enabled = canGoFirst,
                onClick = onFirst,
            )
            PageButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                label = "Previous page",
                enabled = canGoPrevious,
                onClick = onPrevious,
            )

            PageIndicator(
                currentPage = currentPage,
                totalPages = totalPages,
                isLoading = isLoading,
            )

            PageButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                label = "Next page",
                enabled = canGoNext,
                onClick = onNext,
            )
            PageButton(
                icon = Icons.Filled.LastPage,
                label = "Last page",
                enabled = canGoLast,
                onClick = onLast,
            )
        }
    }
}

@Composable
private fun PageIndicator(
    currentPage: Int,
    totalPages: Int,
    isLoading: Boolean,
) {
    if (isLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
        )
        return
    }

    Text(
        text = "$currentPage / $totalPages",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = "Page $currentPage of $totalPages" },
    )
}

@Composable
private fun PageButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
    ) {
        Icon(imageVector = icon, contentDescription = label)
    }
}
