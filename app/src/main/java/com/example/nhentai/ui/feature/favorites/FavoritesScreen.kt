package com.example.nhentai.ui.feature.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.feature.home.GalleryCard
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Favourites: the signed-in account's saved galleries.
 *
 * Structurally the same as Home -- a two-column grid with an explicit page bar --
 * because it is the same kind of screen. What differs is the empty state, which
 * has two forms, and the action available on each card.
 */
@Composable
fun FavoritesRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // Survives leaving the composition, so returning from a gallery lands where the
    // list was left rather than at the top.
    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is FavoritesEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    // Scroll drives the bottom bar, as on Home. No chrome observer is needed for a
    // header here because this screen does not have one.
    //
    // Keyed on the grid state alone, exactly as Home is. Adding `isSignedIn` made the
    // observer restart whenever that flipped, and a restart drops the running
    // `snapshotFlow` along with the last-index bookkeeping -- so the deltas it
    // reported afterwards were wrong and the bar only ever slid part of the way.
    LaunchedEffect(gridState) {
        chrome.attachScope(this)

        var lastOffset = gridState.firstVisibleItemScrollOffset
        var lastIndex = gridState.firstVisibleItemIndex

        androidx.compose.runtime.snapshotFlow {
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

    // A page change starts at the top without moving the chrome: a programmatic
    // jump is still a scroll and would otherwise slide the bar out on every turn.
    //
    // Seeded with the page state starts at rather than a sentinel. A sentinel made
    // the very first pass differ from it, so entering the screen ran a
    // `scrollToItem(0)` on an already-top list and held the scroll lock for two
    // frames doing it -- the first drag after opening the tab was swallowed.
    var resetForPage by rememberSaveable { mutableStateOf(uiState.currentPage) }

    LaunchedEffect(uiState.currentPage) {
        if (resetForPage == uiState.currentPage) return@LaunchedEffect
        resetForPage = uiState.currentPage
        chrome.holdDuringProgrammaticScroll {
            gridState.scrollToItem(0)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        FavoritesContent(
            uiState = uiState,
            gridState = gridState,
            onSignInClick = onSignInClick,
            onGalleryClick = onGalleryClick,
            onToggle = viewModel::toggleFavorite,
            onFirst = viewModel::goToFirstPage,
            onPrevious = viewModel::goToPreviousPage,
            onNext = viewModel::goToNextPage,
            onLast = viewModel::goToLastPage,
            onRetry = viewModel::retry,
            chromeFraction = chrome.fraction,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        )
    }
}

@Composable
private fun FavoritesContent(
    uiState: FavoritesUiState,
    gridState: LazyGridState,
    onSignInClick: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    onToggle: (Long) -> Unit,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onRetry: () -> Unit,
    chromeFraction: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var pagerHeight by remember { mutableStateOf(68.dp) }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            // Signed out is not "no favourites" -- the difference matters, because
            // one is fixable by signing in and the other is not.
            !uiState.isSignedIn -> {
                Box(
                    Modifier.fillMaxSize().statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.Lock,
                        title = "Sign in to see favorites",
                        description = "Favorites are saved to your account, so they " +
                            "are available on every device you sign in on.",
                    )
                }
                SignInPrompt(
                    onClick = onSignInClick,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                )
            }

            uiState.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            uiState.error != null && uiState.galleries.isEmpty() -> {
                Box(
                    Modifier.fillMaxSize().statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.FavoriteBorder,
                        title = "Could not load favorites",
                        description = uiState.error.message,
                        actionLabel = "Retry",
                        onAction = onRetry,
                    )
                }
            }

            uiState.isEmpty -> {
                Box(
                    Modifier.fillMaxSize().statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.FavoriteBorder,
                        title = "No favorites yet",
                        description = "Tap the heart on a gallery to save it here.",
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
                        // The status bar is always kept so no card lands under the
                        // clock; the page bar's slot is its measured height.
                        top = statusBarsPaddingValue(),
                        bottom = pagerHeight + 12.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(uiState.galleries, key = { it.id }) { gallery ->
                        FavoriteCard(
                            gallery = gallery,
                            isUpdating = gallery.id in uiState.updatingIds,
                            onClick = { bounds -> onGalleryClick(gallery.id, bounds) },
                            onToggle = { onToggle(gallery.id) },
                        )
                    }
                }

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
                            // Follows the bottom bar down; nothing underneath to
                            // catch it, so the travel is bounded.
                            translationY = (1f - chromeFraction) * with(density) {
                                PAGER_TRAVEL.toPx()
                            }
                        },
                )
            }
        }
    }
}

/**
 * A gallery card with a favourite toggle.
 *
 * The heart is drawn over the cover rather than beside the title, so it lands on
 * the same spot on every card regardless of how long the title is.
 *
 * Tapping it toggles rather than removes. The card stays put either way -- see
 * [FavoritesViewModel.toggleFavorite] for why.
 */
@Composable
private fun FavoriteCard(
    gallery: Gallery,
    isUpdating: Boolean,
    onClick: (Rect) -> Unit,
    onToggle: () -> Unit,
) {
    Box {
        GalleryCard(gallery = gallery, onClick = onClick)

        androidx.compose.material3.FilledIconButton(
            onClick = onToggle,
            enabled = !isUpdating,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(32.dp),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.primary,
            ),
        ) {
            when {
                isUpdating -> CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )

                // Filled means saved, outlined means not. The card is still here
                // because the user may have tapped by mistake and a second tap
                // puts it back.
                gallery.isFavorited -> androidx.compose.material3.Icon(
                    Icons.Filled.Favorite,
                    contentDescription = "Remove from favorites",
                    modifier = Modifier.size(18.dp),
                )

                else -> androidx.compose.material3.Icon(
                    Icons.Outlined.FavoriteBorder,
                    contentDescription = "Add to favorites",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SignInPrompt(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        Text("Sign in")
    }
}

/** Status bar height as a padding value. */
@Composable
private fun statusBarsPaddingValue(): Dp {
    val density = LocalDensity.current
    return with(density) {
        androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density).toDp()
    }
}

/**
 * How far the page bar travels as the bottom bar hides.
 *
 * Bounded rather than matching the bar's full height: this bar sits inside the
 * scaffold's content area, which does not grow when the navigation bar goes, so a
 * full-height travel would push it off the bottom edge.
 */
private val PAGER_TRAVEL = 12.dp
