package com.example.nhentai.ui.feature.home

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
 * Floating page navigator.
 *
 * Kept on screen at all times rather than appended to the end of the grid: a page
 * holds 60 galleries, so reaching the bottom just to change page would mean a lot
 * of scrolling for a trivial action.
 *
 * All four buttons stay visible and are disabled when not applicable, so the
 * control never changes width or shifts the page label around.
 */
@Composable
fun PageBar(
    state: HomeUiState,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Reports the bar's full vertical footprint, including its own bottom margin.
     *
     * The grid needs this to reserve space so the last row is not hidden behind
     * the bar. Measuring beats a shared constant: the pill above learned that the
     * hard way when `SegmentedButton` changed height and the constant went stale.
     */
    onHeightChanged: (Dp) -> Unit = {},
) {
    val density = LocalDensity.current

    Surface(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            .onSizeChanged { size ->
                // `onSizeChanged` fires for the padded node, so the reported height
                // is the surface plus its margin — exactly what the grid must skip.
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
                enabled = state.canGoFirst,
                onClick = onFirst,
            )

            PageButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                label = "Previous page",
                enabled = state.canGoPrevious,
                onClick = onPrevious,
            )

            PageIndicator(state = state)

            PageButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                label = "Next page",
                enabled = state.canGoNext,
                onClick = onNext,
            )

            PageButton(
                icon = Icons.Filled.LastPage,
                label = "Last page",
                enabled = state.canGoLast,
                onClick = onLast,
            )
        }
    }
}

@Composable
private fun PageIndicator(state: HomeUiState) {
    if (state.isPageLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
        )
        return
    }

    Text(
        text = state.pageLabel,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = "Page ${state.currentPage} of ${state.totalPages}" },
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
