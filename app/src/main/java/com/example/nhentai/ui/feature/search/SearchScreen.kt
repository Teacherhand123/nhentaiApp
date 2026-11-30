package com.example.nhentai.ui.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.FloatingPill
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.feature.home.GalleryCard
import com.example.nhentai.ui.navigation.BottomBarHeight
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Search screen.
 *
 * The screen has two shapes and they behave differently on purpose:
 *
 * - **Before a search**, only the query box is shown and the whole page behaves
 *   like a landing screen; there is nothing to scroll, so nothing hides.
 * - **After a search**, the query box and sort row pin to the top and stay there.
 *   Changing the query is the most likely next action, and hiding the field would
 *   mean scrolling back up to reach it. Only the results scroll.
 */
@Composable
fun SearchRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()

    // The bottom bar still reacts to the results list: it is what frees the lower
    // part of the screen for artwork. The header deliberately does not.
    LaunchedEffect(gridState) {
        chrome.attachScope(this)

        var lastOffset = gridState.firstVisibleItemScrollOffset
        var lastIndex = gridState.firstVisibleItemIndex

        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val delta = if (index != lastIndex) {
                val rowHeight = gridState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == index }
                    ?.size
                    ?.height
                    ?.toFloat()
                    ?: gridState.layoutInfo.viewportSize.height.toFloat()

                (index - lastIndex) * rowHeight
            } else {
                (offset - lastOffset).toFloat()
            }
            lastIndex = index
            lastOffset = offset
            chrome.onScroll(delta)
        }
    }

    // A new result set starts at the top, without moving the chrome.
    LaunchedEffect(uiState.activeQuery, uiState.activeSort) {
        chrome.holdDuringProgrammaticScroll {
            gridState.scrollToItem(0)
        }
    }

    SearchContent(
        uiState = uiState,
        onQueryChange = viewModel::onQueryChange,
        onSortChange = viewModel::onSortChange,
        onExampleClick = viewModel::applyExample,
        onClear = viewModel::clear,
        onFirst = viewModel::goToFirstPage,
        onPrevious = viewModel::goToPreviousPage,
        onNext = viewModel::goToNextPage,
        onLast = viewModel::goToLastPage,
        onRetry = viewModel::retry,
        onGalleryClick = onGalleryClick,
        gridState = gridState,
        chromeFraction = chrome.fraction,
        modifier = modifier,
    )
}

@Composable
private fun SearchContent(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSortChange: (GallerySortOrder) -> Unit,
    onExampleClick: (String) -> Unit,
    onClear: () -> Unit,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onRetry: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    gridState: LazyGridState,
    chromeFraction: Float,
    modifier: Modifier = Modifier,
) {
    // The field owns cursor and selection; the text also lives in the ViewModel so
    // highlighting and the request can never disagree with what is shown.
    var fieldValue by remember(uiState.query) {
        mutableStateOf(TextFieldValue(uiState.query, TextRange(uiState.query.length)))
    }

    var pagerHeight by remember { mutableStateOf(68.dp) }

    // Sorting only means something once there are results to order.
    val showSortRow = uiState.hasSearched && !uiState.hasSyntaxError

    Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Transparent strip behind the status bar and the pills.
        //
        // Painted in the page's own background *up to* the status bar only -- not
        // through it. Everything above stays clear so the scrim drawn at the root
        // is what shows there, which is what makes the top of this screen match
        // Home: artwork-free, tinted by the scrim, with the chrome floating on top
        // rather than sitting on a separate coloured band.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchField(
                value = fieldValue,
                onValueChange = { newValue ->
                    fieldValue = newValue
                    onQueryChange(newValue.text)
                },
                tokens = uiState.parsed.tokens,
                onClear = {
                    fieldValue = TextFieldValue("")
                    onClear()
                },
            )

            // The underline in the field says "something here is wrong"; this says
            // what. Colour alone would not survive greyscale.
            uiState.parsed.errors.firstOrNull()?.let { error ->
                Text(
                    messageFor(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            if (showSortRow) {
                SortRow(selected = uiState.sort, onSelect = onSortChange)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Results(
                uiState = uiState,
                gridState = gridState,
                onExampleClick = onExampleClick,
                onRetry = onRetry,
                onGalleryClick = onGalleryClick,
                // The bar's own height plus the margin it is anchored by, so the
                // last row can always be scrolled clear of it.
                bottomInset = pagerHeight + PAGER_BOTTOM_MARGIN,
            )
        }
    }

    // The page bar stays on screen while the results scroll.
    //
    // Its offset comes from the *window* rather than from this Column. The Column
    // is sized by the Scaffold's content area, and that area grows when the bottom
    // bar hides -- so anchoring to the Column's bottom made the bar slide down by
    // the height of the bar that had just disappeared. That is the drift, not the
    // margin. Measuring from the window keeps it in one place.
    if (uiState.galleries.isNotEmpty() && !uiState.hasSyntaxError) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Only what the gesture handle needs, plus a hair.
                //
                // Deliberately not scaled by `navigationBarsPadding` (which reports
                // the handle's own height, ~29dp, and would push the bar up the
                // screen) and not offset by the navigation bar either -- the bar is
                // hidden by the time the user has scrolled, and this control has to
                // stay where it can be reached.
                //
                // The parent Box already stops at the system's bottom inset, so all
                // that is left is the few pixels of visual gap.
                .padding(bottom = PAGER_BOTTOM_MARGIN),
            contentAlignment = Alignment.BottomCenter,
        ) {
            PageBar(
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                isLoading = uiState.isPageLoading,
                onFirst = onFirst,
                onPrevious = onPrevious,
                onNext = onNext,
                onLast = onLast,
                onHeightChanged = { pagerHeight = it },
                // Almost flush with the handle underneath. Home keeps the default
                // 12dp because it sits on the navigation bar, not the handle.
                bottomMargin = 0.dp,
            )
        }
    }
    }
}

/**
 * Gap between the page bar and the gesture handle.
 *
 * Counts the surface's own bottom margin (12dp inside [PageBar]) plus the few
 * pixels of visual separation asked for, so the total is what shows on screen
 * rather than what the caller adds on top of an unknown inner padding.
 */
private val PAGER_BOTTOM_MARGIN = 4.dp

/** The grid, or whatever stands in for it. */
@Composable
private fun Results(
    uiState: SearchUiState,
    gridState: LazyGridState,
    onExampleClick: (String) -> Unit,
    onRetry: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    bottomInset: Dp,
) {
    when {
        uiState.isEmptyQuery -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Search syntax", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Tap an example to add it to the query.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SearchExampleChips(onExampleClick = onExampleClick)
            }
        }

        uiState.hasSyntaxError -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Fix the highlighted term to search.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        uiState.isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        uiState.error != null && uiState.galleries.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = "Search failed",
                    description = uiState.error.message,
                    actionLabel = "Retry",
                    onAction = onRetry,
                )
            }
        }

        uiState.showEmptyResults -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = "No results",
                    description = "Nothing matched \"${uiState.activeQuery}\".",
                )
            }
        }

        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 4.dp,
                    bottom = bottomInset + 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(uiState.galleries, key = { it.id }) { gallery ->
                    GalleryCard(
                        gallery = gallery,
                        onClick = { bounds -> onGalleryClick(gallery.id, bounds) },
                    )
                }
            }
        }
    }
}

/**
 * Sort selector, inside its own pill.
 *
 * Plain text with an underline on the selected option rather than chips: a
 * FilterChip brings a filled background of its own, so five of them inside a pill
 * read as pills within a pill and bury the shared surface.
 */
@Composable
private fun SortRow(
    selected: GallerySortOrder,
    onSelect: (GallerySortOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        GallerySortOrder.DATE to "Newest",
        GallerySortOrder.POPULAR_TODAY to "Today",
        GallerySortOrder.POPULAR_WEEK to "Week",
        GallerySortOrder.POPULAR_MONTH to "Month",
        GallerySortOrder.POPULAR to "All time",
    )

    FloatingPill(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(options.size) { index ->
                val (option, label) = options[index]
                val isSelected = option == selected
                TextButton(
                    onClick = { onSelect(option) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        textDecoration = if (isSelected) TextDecoration.Underline else null,
                    )
                }
            }
        }
    }
}
