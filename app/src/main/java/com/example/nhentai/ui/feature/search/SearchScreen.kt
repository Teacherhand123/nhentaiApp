package com.example.nhentai.ui.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.layout.onSizeChanged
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
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Search screen: query box, sort selector, results grid and a page bar.
 *
 * The chrome behaves like Home's: scrolling down slides the search controls up and
 * the bottom bar down; scrolling back up brings both back along the same path.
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

    // Feed scroll deltas into the shared chrome state, exactly as Home does.
    LaunchedEffect(gridState) {
        chrome.attachScope(this)

        var lastOffset = gridState.firstVisibleItemScrollOffset
        var lastIndex = gridState.firstVisibleItemIndex

        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val delta = if (index != lastIndex) {
                // Measured row height rather than a constant: it changes with the
                // card ratio and the screen width.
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

    // A new result set starts at the top, without moving the chrome: a
    // programmatic jump is still a scroll and would otherwise slide it out.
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

    val density = LocalDensity.current
    // Measured, not assumed -- the same lesson the home screen's pill taught.
    var headerHeight by remember { mutableStateOf(96.dp) }
    var pagerHeight by remember { mutableStateOf(68.dp) }

    // How far up the header travels when fully hidden: its own height plus the
    // status bar inset it sits below, so it clears the top edge completely.
    val statusBarInset = with(density) {
        WindowInsets.statusBars.getTop(density).toDp()
    }
    val headerOffset = with(density) { (headerHeight + statusBarInset).toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header: the field and the sort row, each its own pill with
            // transparent space between them.
            //
            // Laid out in the Column rather than floating over the grid. Floating
            // is what broke the layout: the grid then has to reserve the header's
            // space from underneath, and any adjustment to that reservation
            // remeasures the scroll container mid-drag. A Column slot simply
            // shrinks as the header slides out of it, which is both simpler and
            // what the grid expects.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured != headerHeight) headerHeight = measured
                    }
                    .graphicsLayer {
                        alpha = chromeFraction
                        translationY = -(1f - chromeFraction) * headerOffset
                    }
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

                // The underline in the field says "something here is wrong"; this
                // says what. Colour alone would not survive greyscale.
                uiState.parsed.errors.firstOrNull()?.let { error ->
                    Text(
                        messageFor(error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                SortRow(selected = uiState.sort, onSelect = onSortChange)
            }

            // Results take whatever height the header is not using. As the header
            // slides up it keeps its slot, so the grid does not jump; the content
            // only grows once the header has actually gone.
            Box(Modifier.weight(1f)) {
                Results(
                    uiState = uiState,
                    gridState = gridState,
                    onExampleClick = onExampleClick,
                    onRetry = onRetry,
                    onGalleryClick = onGalleryClick,
                    bottomInset = pagerHeight,
                )
            }
        }

        // Page bar: stays on screen and only rides down with the bottom bar, so it
        // is still reachable after scrolling to the end of the results. Fading it
        // out would take away the one control a user wants at the bottom of a list.
        if (uiState.galleries.isNotEmpty() && !uiState.hasSyntaxError) {
            PageBar(
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                isLoading = uiState.isPageLoading,
                onFirst = onFirst,
                onPrevious = onPrevious,
                onNext = onNext,
                onLast = onLast,
                onHeightChanged = { pagerHeight = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        // Rides down with the bottom bar but stops while still on
                        // screen. Moving it by its full height would push it past
                        // the bottom of the content area -- that area does not grow
                        // when the bar disappears, so "follow the bar" cannot mean
                        // "follow it all the way out". The user needs this control
                        // most at the end of a long list, which is exactly when the
                        // bar is hidden.
                        translationY = (1f - chromeFraction) * with(density) {
                            PAGER_TRAVEL.toPx()
                        }
                    },
            )
        }
    }
}

/**
 * How far the page bar slides when the chrome hides.
 *
 * Deliberately much less than its own height. The content area does not grow when
 * the bottom bar goes away, so sliding by the full height -- which is what Home
 * does, because its bar sits in the scaffold's bottom slot -- would push this one
 * off the bottom edge entirely. It has to stay reachable: the end of a long result
 * list is exactly where the user wants it.
 */
private val PAGER_TRAVEL = 16.dp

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
            // Nothing searched yet: teach the syntax rather than show an empty grid.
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
                    // Naming the query matters: results lag the field by the
                    // debounce interval, so without it the message can look like it
                    // refers to something else.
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
                    // Reserve the page bar's footprint: it sits over the grid's
                    // last row, and the user needs to be able to scroll past it.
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
 * Plain text with an underline on the selected option, rather than chips: a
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
