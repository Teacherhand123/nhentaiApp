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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.R
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.ui.common.searchLabel
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.FloatingPill
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.component.PageBarDefaults
import com.example.nhentai.ui.feature.home.GalleryCard
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Search screen: query box, sort selector, results grid and a page bar.
 *
 * The header floats over the grid rather than occupying a slot above it. That is
 * what lets the results reach the top of the display when the chrome hides, and
 * what makes the space between the two pills show the artwork behind them instead
 * of a solid strip.
 *
 * # What makes that safe
 *
 * Fitting a floating header to a scrolling list is easy to get wrong, and the
 * obvious version is wrong in a way that only shows up under a finger. Putting
 * `padding(top = headerHeight * fraction)` on the grid's *parent* changes the
 * container's measured height every frame, and a scroll container that resizes
 * mid-drag moves its content out from under the touch -- the list appears to
 * outrun the finger. Reserving the same space through the grid's own
 * `contentPadding` does not participate in measurement at all, which is why Home
 * does it that way and why this does now too.
 */
@Composable
fun SearchRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Survives leaving the composition, so returning from a gallery lands where the
    // list was left rather than at the top.
    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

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
    //
    // Guarded so returning from a gallery does not undo the restored scroll
    // position. A `LaunchedEffect` restarts when this composable re-enters the
    // composition -- which is exactly what happens on the way back -- and although
    // neither key had changed, the reset ran anyway.
    // Seeded with the state starts at, not a sentinel: see the same note on Home.
    var resetForQuery by rememberSaveable { mutableStateOf(uiState.activeQuery) }
    var resetForSort by rememberSaveable { mutableStateOf(uiState.activeSort) }

    LaunchedEffect(uiState.activeQuery, uiState.activeSort) {
        if (resetForQuery == uiState.activeQuery && resetForSort == uiState.activeSort) {
            return@LaunchedEffect
        }
        resetForQuery = uiState.activeQuery
        resetForSort = uiState.activeSort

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
        onGoToPage = viewModel::goToPage,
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
    onGoToPage: (Int) -> Unit,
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

    // Measured, not assumed -- the same lesson Home's pill taught.
    var headerHeight by remember { mutableStateOf(0.dp) }
    var pagerHeight by remember { mutableStateOf(PageBarDefaults.EstimatedHeight) }

    // The strip the header sits below. Reserved inside the grid, never applied to
    // an ancestor, so it does not affect the scroll container's measurement.
    val statusBarInset = with(density) {
        WindowInsets.statusBars.getTop(density).toDp()
    }

    // No navigation-bar inset is read here. This screen is a destination inside
    // NhentaiApp's NavHost, whose `modifier` already subtracts the bottom-bar
    // padding, so the gesture bar is accounted for one level up. Reading
    // `navigationBars` here as well would subtract it twice and float the page bar
    // above the navigation area.

    // Sorting only means something once there are results to order.
    val showSortRow = uiState.hasSearched && !uiState.hasSyntaxError

    // Once there are results the header stays put.
    //
    // The chrome fraction drives the bottom bar, and driving the header from it too
    // would mean the query box disappears exactly when someone is reading results
    // and most likely to want to change the query. Before a search the header is
    // the only thing on screen, so it is left alone there as well; the value that
    // reaches the header is therefore a constant 1f and only the grid's reserved
    // space responds to scrolling.
    val headerVisibility = if (showSortRow) 1f else chromeFraction

    Box(modifier = modifier.fillMaxSize()) {
        // Content fills the whole screen and starts at y=0. The header's space is
        // reserved inside the grid rather than above it, which is what keeps the
        // top of the screen showing artwork once the chrome has gone.
        Results(
            uiState = uiState,
            gridState = gridState,
            onExampleClick = onExampleClick,
            onRetry = onRetry,
            onGalleryClick = onGalleryClick,
            // The header is pinned once there are results, so its space is a
            // constant too. Before a search it is the only thing on screen and
            // there is nothing to scroll, so the same constant is correct there.
            topInset = statusBarInset + headerHeight,
            bottomInset = pagerHeight,
        )

        // Header, floating. Never removed from composition: an early return would
        // make it pop rather than slide.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size ->
                    val measured = with(density) { size.height.toDp() }
                    if (measured != headerHeight) headerHeight = measured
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

        // Page bar, anchored to the bottom of the content area.
        if (uiState.galleries.isNotEmpty() && !uiState.hasSyntaxError) {
            PageBar(
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                isLoading = uiState.isPageLoading,
                onFirst = onFirst,
                onPrevious = onPrevious,
                onNext = onNext,
                onLast = onLast,
                onGoToPage = onGoToPage,
                onHeightChanged = { pagerHeight = it },
                modifier = Modifier.align(Alignment.BottomCenter),

            )
        }
    }
}

/**
 * The grid, or whatever stands in for it.
 *
 * Both insets are applied through the scroll container's own padding, never
 * through a modifier on an ancestor. That distinction is the whole reason this
 * screen scrolls smoothly: `contentPadding` is part of the layout the container
 * computes, whereas padding on the parent changes the container's own size.
 */
@Composable
private fun Results(
    uiState: SearchUiState,
    gridState: LazyGridState,
    onExampleClick: (String) -> Unit,
    onRetry: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    topInset: Dp,
    bottomInset: Dp,
) {
    when {
        uiState.isEmptyQuery -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInset)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.search_syntax_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.search_syntax_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SearchExampleChips(onExampleClick = onExampleClick)
            }
        }

        uiState.hasSyntaxError -> {
            CentredMessage(stringResource(R.string.search_fix_term), topInset)
        }

        uiState.isLoading -> {
            Box(
                Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }

        uiState.error != null && uiState.galleries.isEmpty() -> {
            Box(
                Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.search_failed_title),
                    // The raw exception message: it is whatever the server said,
                    // and ErrorState's own phrasing is not what this screen is
                    // showing -- this is a search-specific empty state with a
                    // retry button, not a generic failure view.
                    description = uiState.error.message,
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = onRetry,
                )
            }
        }

        uiState.showEmptyResults -> {
            Box(
                Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.search_no_results_title),
                    description = stringResource(
                        R.string.search_no_results_desc,
                        uiState.activeQuery,
                    ),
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
                    top = topInset,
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

@Composable
private fun CentredMessage(text: String, topInset: Dp) {
    Box(
        Modifier.fillMaxSize().padding(top = topInset),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    // The five options, in order. Labels come from `searchLabel()`, which is the
    // abbreviated form: the pill has five buttons across and "This week" does not
    // fit where "Week" does.
    val options = listOf(
        GallerySortOrder.DATE,
        GallerySortOrder.POPULAR_TODAY,
        GallerySortOrder.POPULAR_WEEK,
        GallerySortOrder.POPULAR_MONTH,
        GallerySortOrder.POPULAR,
    )

    FloatingPill(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(options.size) { index ->
                val option = options[index]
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
                        option.searchLabel(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        textDecoration = if (isSelected) TextDecoration.Underline else null,
                    )
                }
            }
        }
    }
}
