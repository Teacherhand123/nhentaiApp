package com.example.nhentai.ui.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.ErrorState
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.component.PageBarDefaults
import com.example.nhentai.ui.feature.search.SearchField
import com.example.nhentai.ui.component.TopFloatingPill
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Home screen: a two-column grid of galleries with a Latest / Popular switch and
 * explicit page navigation.
 *
 * There is deliberately no top app bar and no infinite scrolling — the grid starts
 * under the status bar, and each page is fetched on demand so the user always
 * knows where they are in the catalogue.
 */
@Composable
fun HomeRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    /** Opens the search screen; the pill at the top is only an entry point. */
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // Survives leaving the composition.
    //
    // `rememberLazyGridState` is destroyed when this screen leaves the composition,
    // which happens on every navigation to a detail screen. Coming back therefore
    // built a brand new state and the grid snapped to the top -- the position the
    // user had scrolled to was lost. `rememberSaveable` keeps it across that
    // round trip, so returning to the list lands where it was left.
    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }



    // Hide the bottom bar and the tab row while scrolling so the artwork gets the
    // full screen. The scope is handed to ChromeVisibility so it can animate the
    // transition instead of snapping between states.
    LaunchedEffect(gridState) {
        chrome.attachScope(this)

        var lastOffset = gridState.firstVisibleItemScrollOffset
        var lastIndex = gridState.firstVisibleItemIndex

        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val delta = if (index != lastIndex) {
                // Measure the row the list actually uses instead of assuming a
                // fixed height. A hard-coded value breaks as soon as the column
                // count, card aspect ratio, or screen size changes, which makes
                // scroll direction detection unreliable on other devices.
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

    // A new page starts at the top of the grid.
    //
    // `scrollToItem(0)` is itself a scroll, and the scroll observer above would
    // report it: the chrome would slide out as the grid jumped back to the top and
    // then animate back in, which reads as the tab row and bottom bar blinking on
    // every page change. The grid is also told not to drive the chrome while this
    // reset happens, and the chrome is set -- not animated -- to match the state
    // the user was already in.
    // What the grid was last reset for.
    //
    // Without this, returning from a detail screen re-ran the reset: a
    // `LaunchedEffect` restarts whenever this composable re-enters the composition,
    // and although `currentPage` had not changed, the call still happened and undid
    // the restored scroll position. Recording the page makes the first pass after a
    // return a no-op.
    //
    // Seeded with the page the state starts at, not a sentinel: a sentinel made the
    // first pass differ from it, so opening the screen reset an already-top list and
    // held the scroll lock for two frames doing it.
    var resetForPage by rememberSaveable { mutableStateOf(uiState.currentPage) }

    LaunchedEffect(uiState.currentPage) {
        if (resetForPage == uiState.currentPage) return@LaunchedEffect
        resetForPage = uiState.currentPage

        // Keeps whatever the user currently had: shown stays shown, hidden stays
        // hidden. Forcing it visible would contradict the requirement that a page
        // change must not alter chrome state either way.
        chrome.holdDuringProgrammaticScroll {
            gridState.scrollToItem(0)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        // No automatic insets.
        //
        // The app's Scaffold already reserves the bottom bar and the system
        // navigation area in `innerPadding`, and passes that down through the
        // NavHost's padding. Applying the window insets here as well would count
        // the navigation bar twice.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        HomeContent(
            uiState = uiState,
            onSearchClick = onSearchClick,
            onGalleryClick = onGalleryClick,
            onRetry = {
                viewModel.retry()
                viewModel.retryConfig()
            },
            onFirst = viewModel::goToFirstPage,
            onPrevious = viewModel::goToPreviousPage,
            onNext = viewModel::goToNextPage,
            onLast = viewModel::goToLastPage,
            onGoToPage = viewModel::goToPage,
            gridState = gridState,
            // The tab row lives in the top inset and shares the chrome fraction
            // with the bottom bar, so scrolling hides both together.
            chromeFraction = chrome.fraction,
        )
    }
}

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    onSearchClick: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    onRetry: () -> Unit,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onGoToPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    chromeFraction: Float = 1f,
) {
    // Status-bar height in dp, read once per composition instead of applying an
    // inset modifier: the value is needed as a *number* to combine with the pill
    // height, and `windowInsetsPadding` cannot be mixed into a PaddingValues.
    val statusBarInset = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }

    // Measured, not assumed.
    //
    // `SegmentedButton` enforces a 48dp touch target and adds its own padding, so
    // its final height depends on the text scale and the platform version. A
    // hard-coded guess silently became wrong (content slid under the pill) as soon
    // as those changed. The pill now reports what it actually measures to.
    // Seeded rather than 0: the first frame would otherwise reserve no space and
    // the grid would jump once the real height arrived.
    var pillHeight by remember { mutableStateOf(61.dp) }

    // Same treatment for the pager: measured instead of assumed.
    //
    // Seeded with a rough value rather than 0 so the first frame reserves roughly
    // the right space. Starting at 0 caused a visible jump once `onSizeChanged`
    // reported the real height one frame later.
    var pagerHeight by remember { mutableStateOf(PageBarDefaults.EstimatedHeight) }

    when {
        uiState.isLoading && uiState.galleries.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        uiState.error != null && uiState.galleries.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(error = uiState.error, onRetry = onRetry)
            }
        }

        uiState.galleries.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.WifiOff,
                    title = "No galleries",
                    description = "Nothing came back for this page.",
                    actionLabel = "Refresh",
                    onAction = onRetry,
                )
            }
        }

        else -> Box(modifier = modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = GRID_SPACING,
                    end = GRID_SPACING,
                    // The status-bar inset is always kept so no gallery lands under
                    // the clock, and the pill's slot is its measured height. Neither
                    // scales with the chrome any more: the tab switch is fixed, so
                    // its space is fixed too. The overlap is added because the pill
                    // is pushed down by that much.
                    top = statusBarInset + PILL_TOP_OVERLAP + pillHeight,
                    // The scaffold already reserves the bottom bar and the system
                    // navigation area, so only the pager needs extra room — and it
                    // is the pager's *measured* footprint, not a constant.
                    bottom = pagerHeight + 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(GRID_SPACING),
                verticalArrangement = Arrangement.spacedBy(GRID_SPACING),
            ) {
                uiState.configError?.let { configError ->
                    item(key = "config-error", span = { GridItemSpan(maxLineSpan) }) {
                        ConfigErrorBanner(
                            error = configError,
                            onRetry = onRetry,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // No loading row here.
                //
                // `PageBar` already shows a spinner while a page is in flight, and
                // it is the control the user just pressed -- the feedback belongs
                // there. A second indicator at the top of the grid also landed
                // directly under the status bar, so half of it was clipped by the
                // system inset and it read as a glitch rather than progress.
                items(
                    items = uiState.galleries,
                    key = { gallery -> gallery.id },
                ) { gallery ->
                    GalleryCard(
                        gallery = gallery,
                        onClick = { bounds -> onGalleryClick(gallery.id, bounds) },
                    )
                }
            }

            // Top chrome: the search entry point.
            //
            // Pinned above the grid and driven by the same `chromeFraction` as the
            // bottom bar, so scrolling hides both and scrolling back brings both
            // back. Not editable here -- tapping it opens the search screen, where
            // typing and results live together.
            HomeSearchPill(
                onClick = onSearchClick,
                onHeightChanged = { pillHeight = it },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            // The pager sits directly on top of the bottom navigation bar.
            //
            // It follows the bar down as the bar hides, which frees the lower
            // part of the screen for content while keeping the controls reachable
            // in one tap either way.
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
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    // The pager is laid out inside the scaffold content, which has
                    // already been inset by the bar. Adding that height again would
                    // float it far above the bar. Zero padding is therefore correct
                    // while the bar is shown, and it stays put as the bar fades.
                    .padding(bottom = 0.dp),
            )
        }
    }
}

/**
 * Floating Latest/Popular switch, styled like [PageBar] so the two read as one
 * family of controls.
 *
 * Scrolling down slides it up off the top edge; scrolling back up brings it in
 * from above. The offset is driven by the same `visibility` fraction as the
 * bottom bar, but the component is never removed from composition: an early
 * `return` would make it pop in and out instead of moving.
 */
@Composable
private fun HomeSearchPill(
    onClick: () -> Unit,
    onHeightChanged: (Dp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    // Measured height, reported upward so the grid reserves exactly this much
    // space rather than a guess at it.
    var measuredHeight by remember { mutableStateOf(0.dp) }

    // Fixed in place, like Home's tab switch was: it is the entry point to search
    // from the whole feed, and a field that has to be scrolled back for is worse
    // than the small amount of screen it costs.
    //
    // Pushed down by [PILL_TOP_OVERLAP] so there is a little air between the pill
    // and the status bar rather than the pill starting flush against it.
    TopFloatingPill(
        modifier = modifier
            // Inset by the same amount as the grid's content, so the pill's edges
            // line up with the cards below it. Filling the screen width made it
            // wider than the artwork by exactly that inset on each side, which
            // looked like a mistake rather than a choice.
            .padding(horizontal = GRID_SPACING)
            .fillMaxWidth()
            .onSizeChanged { size ->
                val height = with(density) { size.height.toDp() }
                if (height != measuredHeight) {
                    measuredHeight = height
                    onHeightChanged(height)
                }
            },
        extraTopPadding = PILL_TOP_OVERLAP,
    ) {
        // Reuses the search screen's field in its read-only form: same pill, same
        // placeholder, but a tap opens the search screen instead of typing here.
        // No horizontal padding of its own -- the pill already carries it.
        SearchField(
            value = TextFieldValue(""),
            onValueChange = {},
            tokens = emptyList(),
            onClear = {},
            readOnly = true,
            onReadOnlyClick = onClick,
        )
    }
}

/**
 * Edge spacing of the gallery grid.
 *
 * Used for the grid's content padding and its item spacing, and for the search
 * pill above it, so the pill's edges are flush with the cards below rather than a
 * couple of dozen pixels wider.
 */
private val GRID_SPACING = 12.dp

/**
 * Air between the status bar and the tab pill.
 *
 * The pill previously started immediately below the status bar inset, which put its
 * top edge right against the scrim's lower edge -- the two read as one block rather
 * than as a pill floating over the artwork. A little padding separates them without
 * pushing the control far enough down to feel detached from the top of the screen.
 */
private val PILL_TOP_OVERLAP = 10.dp

@Composable
private fun ConfigErrorBanner(
    error: ApiException,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Card(
        modifier = modifier,
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Using fallback image servers. ${error.message}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = onRetry) {
                Text("Retry")
            }
        }
    }
}




