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
 * The chrome behaves like Home's: scrolling down slides the search field and sort
 * row up and out while the bottom bar drops away; scrolling back up brings both
 * back along the same path. Both are driven by the shared [ChromeVisibility]
 * fraction, so the motion matches the rest of the app instead of being a second,
 * slightly different animation.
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

    // A new result set starts at the top; without this the grid stays scrolled
    // where the previous query left it, with the new first page above the fold.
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

    // How far up the header travels when fully hidden. Its own height plus the
    // status bar inset it sits below, so it clears the top edge completely.
    val statusBarInset = with(density) {
        WindowInsets.statusBars.getTop(density).toDp()
    }
    val headerOffset = with(density) { (headerHeight + statusBarInset).toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        // The header scrolls away as one piece: the field, its error line and the
        // sort row are a single control surface, so they move together.
        //
        // It floats above the grid rather than taking a slot in a Column. A slot
        // would leave its background and its empty space behind after it slid
        // away; floating means the grid really does start at the top of the
        // screen when the chrome is hidden, which is what "show as much content as
        // possible" means. The grid reserves room for it with contentPadding.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Measured here, in the same node that is translated, so the slide
                // distance always matches what is actually on screen.
                .onSizeChanged { size ->
                    val measured = with(density) { size.height.toDp() }
                    if (measured != headerHeight) headerHeight = measured
                }
                .graphicsLayer {
                    alpha = chromeFraction
                    translationY = -(1f - chromeFraction) * headerOffset
                },
        ) {
            Column(
                modifier = Modifier
                    // The inset lives here rather than on the translated layer, so
                    // the content can slide above y=0 without being clipped.
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                // Same spacing the home screen puts between its controls.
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
        }

        // No layout padding driven by chromeFraction here.
        //
        // An earlier version put `headerHeight * chromeFraction` on this Box. That
        // value changes on every scroll frame, so the grid was being remeasured
        // continuously -- and a scroll container that shrinks while the finger is
        // down moves the content under it, which is why dragging felt like it was
        // outrunning the finger. The space is now reserved inside the scroll
        // container (contentPadding), which does not affect its measurement.
        Box(Modifier.fillMaxSize()) {
            when {
                uiState.isEmptyQuery -> {
                    // Nothing searched yet: teach the syntax rather than show an
                    // empty grid.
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
                            // Naming the query matters: results lag the field by
                            // the debounce interval, so without it the message can
                            // look like it refers to something else.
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
                            // Reserved inside the scroll container rather than on
                            // its parent, so the header's space does not change the
                            // grid's measurement as it animates away.
                            top = headerHeight,
                            // Leave room for the page bar so the last row is not
                            // hidden behind it.
                            bottom = pagerHeight + 12.dp,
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

            // Page bar, laid out over the content exactly as Home does it: it rides
            // down with the bottom bar, so it stays reachable in one tap whether
            // the chrome is showing or not.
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
                            // Slid down and out of the way, not faded.
                            //
                            // The bottom bar moves down as it hides, so fading the
                            // page bar in place left a ghost floating over the
                            // content where the bar used to be. Moving it by its own
                            // height keeps it attached to the bar, exactly as Home
                            // does it.
                            translationY = (1f - chromeFraction) *
                                with(density) { pagerHeight.toPx() }
                        },
                )
            }
        }
    }
}

/**
 * Sort selector.
 *
 * Filter chips rather than a dropdown: five options fit, and one tap beats two.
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
                // Plain text with an underline for the selected one, rather than a
                // FilterChip. A chip brings its own filled background, so five of
                // them inside a pill read as pills-within-a-pill and bury the
                // shared surface. Only the emphasis colour and weight change here,
                // which keeps the capsule visible as one object.
                TextButton(
                    onClick = { onSelect(option) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        textDecoration = if (isSelected) {
                            androidx.compose.ui.text.style.TextDecoration.Underline
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}
