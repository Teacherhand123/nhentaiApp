package com.example.nhentai.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.R
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.ErrorState
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.component.PageBarDefaults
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
    /** Opens the search screen; the button at the top is only an entry point. */
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Whether the filter sheet is open. Local to the route: it is transient UI
    // state with no meaning beyond this screen, and keeping it out of the view
    // model means a rotation simply dismisses it rather than restoring a sheet
    // over a grid that has since been reloaded.
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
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

    val homeMessages = homeMessageTexts()
    LaunchedEffect(viewModel, homeMessages) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(homeMessages.getValue(effect.message))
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
        // The padding is discarded, not forgotten: its only real content is the
        // bottom-bar height, which the NavHost in NhentaiApp already applies, and
        // the grid reserves the pager's footprint through its own contentPadding.
        @Suppress("UNUSED_EXPRESSION")
        innerPadding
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
            // The buttons ride with the bottom bar: one fraction, one animation,
            // all of them out of the way while reading and all back on the way up.
            chromeFraction = chrome.fraction,
            onFilterClick = { showFilterSheet = true },
        )

        if (showFilterSheet) {
            FeedFilterSheet(
                initial = uiState.filter,
                // The view model decides whether this changed anything; an
                // untouched draft is a no-op rather than a reload.
                onApply = viewModel::applyFilter,
                onDismiss = { showFilterSheet = false },
            )
        }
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
    /** 1f = shown, 0f = scrolled away. Shared with the bottom bar. */
    chromeFraction: Float = 1f,
    onFilterClick: () -> Unit = {},
) {
    // Status-bar height in dp, read once per composition instead of applying an
    // inset modifier: the value is needed as a *number* to combine with the pill
    // height, and `windowInsetsPadding` cannot be mixed into a PaddingValues.
    val statusBarInset = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }

    // Measured, not assumed: the search button reports how far down its lower edge
    // lands, and the grid reserves exactly that. Seeded with the status-bar inset
    // plus the button's own offset rather than 0, so the first frame does not
    // reserve nothing and then jump once the real height arrives.
    var pillHeight by remember { mutableStateOf(SEARCH_BUTTON_SIZE + PILL_TOP_OVERLAP) }

    // Same treatment for the pager: measured instead of assumed.
    //
    // Seeded with a rough value rather than 0 so the first frame reserves roughly
    // the right space. Starting at 0 caused a visible jump once `onSizeChanged`
    // reported the real height one frame later.
    var pagerHeight by remember { mutableStateOf(PageBarDefaults.EstimatedHeight) }

    Box(modifier = modifier.fillMaxSize()) {
    when {
        uiState.isLoading && uiState.galleries.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        uiState.error != null && uiState.galleries.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(error = uiState.error, onRetry = onRetry)
            }
        }

        uiState.galleries.isEmpty() -> {
            // A filter that matched nothing is not "nothing came back": the two
            // need different advice, and only one of them is fixed by refreshing.
            // Refresh here would re-issue the same query with the same lack of
            // results, which looks broken.
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (uiState.hasActiveFilter) {
                    EmptyState(
                        icon = Icons.Outlined.FilterAlt,
                        title = stringResource(R.string.home_empty_filter_title),
                        description = stringResource(R.string.home_empty_filter_desc),
                        actionLabel = stringResource(R.string.home_empty_filter_action),
                        onAction = onFilterClick,
                    )
                } else {
                    EmptyState(
                        icon = Icons.Outlined.WifiOff,
                        title = stringResource(R.string.home_empty_title),
                        description = stringResource(R.string.home_empty_desc),
                        actionLabel = stringResource(R.string.home_empty_action),
                        onAction = onRetry,
                    )
                }
            }
        }

        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = GRID_SPACING,
                    end = GRID_SPACING,
                    // The status-bar inset is always kept so no gallery lands under
                    // the clock. [pillHeight] already contains the status-bar inset
                    // and the gap under it -- the search button reports its full
                    // offset from the top of the content -- so adding the inset
                    // here as well would reserve it twice.
                    top = maxOf(statusBarInset + PILL_TOP_OVERLAP, pillHeight),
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
        }
    }

            // Top chrome: the search and filter entry points.
            //
            // Two round buttons in the top-right corner rather than a full-width
            // pill across the top. They stay pinned above the grid -- these are the
            // ways into search and filtering from the whole feed, and a control that
            // has to be scrolled back for would be worse than the space it costs --
            // but they occupy a corner instead of a band, so the artwork reaches the
            // top of the screen on the left.
            //
            // The funnel sits outermost because it changes what the feed *is*,
            // where search opens a screen that replaces it; putting the destructive
            // one nearest the edge keeps the two from being confused.
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeRoundButton(
                    icon = Icons.Outlined.FilterAlt,
                    contentDescription = stringResource(R.string.home_filter_cd),
                    onClick = onFilterClick,
                    visibility = chromeFraction,
                    onHeightChanged = { pillHeight = it },
                    // A dot rather than a count: what matters at a glance is that
                    // the feed is narrowed at all, and a number would invite the
                    // question of what it counts.
                    showBadge = uiState.hasActiveFilter,
                )

                HomeRoundButton(
                    icon = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.nav_search),
                    onClick = onSearchClick,
                    visibility = chromeFraction,
                )
            }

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

/**
 * Round button that opens the search screen.
 *
 * It used to be a full-width pill containing a read-only copy of the search field.
 * That read as an editable field that refused to accept typing, and it covered the
 * artwork across the whole top of the screen. A round button says "an action"
 * rather than "an input", costs a fraction of the space, and sits in the corner
 * next to the content instead of on top of it.
 *
 * The height is reported upward so the grid reserves exactly what this occupies
 * rather than a guess at it.
 */
@Composable
private fun HomeRoundButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    /** 1f = fully shown, 0f = scrolled away. */
    visibility: Float,
    modifier: Modifier = Modifier,
    onHeightChanged: (Dp) -> Unit = {},
    /** Draws a small accent dot when the control has something to report. */
    showBadge: Boolean = false,
) {
    val density = LocalDensity.current

    var measuredHeight by remember { mutableStateOf(0.dp) }

    // The same "air under the status bar" the pill had, so the control does not
    // start flush against the scrim's lower edge and read as one block with it.
    //
    // Read rather than applied through `windowInsetsPadding`: the offset is also
    // needed as a number for the slide below, and a modifier cannot be combined
    // with a translated parent.
    val topOffset = with(density) { WindowInsets.statusBars.getTop(this).toDp() } +
        PILL_TOP_OVERLAP

    // Sliding up and fading out together, driven by the same fraction the bottom
    // bar uses, so the two move as one system rather than as two controls that
    // happen to animate at the same time. A small overshoot sends it just past
    // the screen edge so no sliver is left hanging under the status bar once it
    // is fully hidden.
    val slide = with(density) { (SEARCH_BUTTON_SIZE + PILL_SLIDE_OVERSHOOT).toPx() }
    val translation = -slide * (1f - visibility.coerceIn(0f, 1f))

    Box(modifier = modifier.padding(top = topOffset)) {
        Surface(
            modifier = Modifier
                .size(SEARCH_BUTTON_SIZE)
                .graphicsLayer {
                    translationY = translation
                    alpha = visibility.coerceIn(0f, 1f)
                }
                .onSizeChanged { size ->
                    val height = with(density) { size.height.toDp() } + topOffset
                    if (height != measuredHeight) {
                        measuredHeight = height
                        onHeightChanged(height)
                    }
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = SEARCH_BUTTON_ALPHA),
            tonalElevation = SEARCH_BUTTON_TONAL_ELEVATION,
            shadowElevation = SEARCH_BUTTON_SHADOW_ELEVATION,
        ) {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        // A circular ripple would be clipped to the square bounds
                        // of this box; an unbounded one spills past the circle's
                        // edge, which is what makes it read as a circle.
                        indication = androidx.compose.material3.ripple(
                            bounded = false,
                            radius = SEARCH_BUTTON_SIZE / 2,
                        ),
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(BUTTON_ICON_SIZE),
                )
            }
        }

        // Drawn outside the button's surface so it is not clipped by the circle.
        if (showBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer { alpha = visibility.coerceIn(0f, 1f) }
                    .size(BADGE_SIZE)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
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
 * Air between the status bar and the button row, and the button diameter.
 *
 * Both live in [HomeChrome] because the filter popup positions itself against
 * this row and must not keep a second copy of the numbers.
 */
private val PILL_TOP_OVERLAP: Dp get() = HomeChrome.TopOverlap
private val SEARCH_BUTTON_SIZE: Dp get() = HomeChrome.ButtonSize
private val BUTTON_GAP: Dp get() = HomeChrome.ButtonGap

/** Icon size inside a round button; leaves a comfortable ring of surface. */
private val BUTTON_ICON_SIZE = 22.dp

/** Diameter of the "something is filtered" dot. */
private val BADGE_SIZE = 10.dp

/**
 * How far past its own height the button travels when hidden.
 *
 * Without this the control stops exactly at its resting top edge, leaving a
 * hairline of the circle under the status bar. A few dp of overshoot sends it
 * cleanly off screen; the slide is short enough that the extra distance is not
 * perceptible.
 */
private val PILL_SLIDE_OVERSHOOT = 8.dp

/**
 * Opacity of the button's surface.
 *
 * Nearly opaque, matching the page bar and the old pill: enough of the artwork
 * shows through that the button feels attached to the page rather than pasted on,
 * while the magnifier stays legible over a light cover.
 */
private const val SEARCH_BUTTON_ALPHA = 0.94f

private val SEARCH_BUTTON_TONAL_ELEVATION = 3.dp
private val SEARCH_BUTTON_SHADOW_ELEVATION = 6.dp

/**
 * The failure notices, as text.
 *
 * Resolved in one pass so a notice that arrives mid-rebuild still comes out in a
 * single language, rather than half the old one and half the new.
 */
@Composable
private fun homeMessageTexts(): Map<HomeMessage, String> = mapOf(
    HomeMessage.RateLimited to stringResource(R.string.err_rate_limited_short),
    HomeMessage.NoConnection to stringResource(R.string.err_no_connection),
    HomeMessage.PageMissing to stringResource(R.string.err_page_missing),
    // ErrorState above already says what went wrong in full; the snackbar only
    // repeats that something did.
    HomeMessage.Generic to stringResource(R.string.err_title_unknown),
)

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
                text = stringResource(R.string.home_config_fallback, error.message),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = onRetry) {
                Text(stringResource(R.string.home_config_retry))
            }
        }
    }
}




