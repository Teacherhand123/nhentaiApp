package com.example.nhentai.ui.feature.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.R
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerTone
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.LocalBannerQueue
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.component.PageBarDefaults
import com.example.nhentai.ui.component.PullToRefresh
import com.example.nhentai.ui.feature.home.GalleryCard
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Favourites: the signed-in account's saved galleries.
 *
 * Built from the same parts as Home -- two-column grid, explicit paging, a page
 * bar that rides with the bottom navigation -- because it is the same kind of
 * screen. The differences are the endpoint it reads, the two empty states, and the
 * absence of the Latest/Popular switch.
 */
@Composable
fun FavoritesRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect, cover: Any) -> Unit,
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

    // Scroll drives the bottom bar, exactly as on Home.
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

    // A new page starts at the top of the grid.
    //
    // Guarded so returning from a gallery does not undo the restored scroll
    // position, and seeded with the starting page so opening the screen is a no-op
    // rather than a reset of a list that is already at the top.
    var resetForPage by rememberSaveable { mutableStateOf(uiState.currentPage) }

    LaunchedEffect(uiState.currentPage) {
        if (resetForPage == uiState.currentPage) return@LaunchedEffect
        resetForPage = uiState.currentPage
        chrome.holdDuringProgrammaticScroll {
            gridState.scrollToItem(0)
        }
    }

    // The app-wide queue rather than one owned by this screen: a notice about a
    // favourite belongs to the same stream as a download finishing or a sign-out.
    val banners = LocalBannerQueue.current

    val favoriteMessages = favoriteMessageTexts()
    // The rate-limited notice embeds the server's own `Retry-After`, which is only
    // known per event, so it cannot be precomputed into the map above. A context
    // pinned to the current configuration is built here instead; that context's
    // Resources then resolve in the selected language.
    val configuration = LocalConfiguration.current
    val baseContext = LocalContext.current
    LaunchedEffect(viewModel, favoriteMessages, configuration, banners) {
        val resources = baseContext.createConfigurationContext(configuration).resources
        viewModel.effects.collect { effect ->
            when (effect) {
                is FavoritesEffect.ShowMessage -> banners.show(
                    BannerMessage(
                        text = when (val message = effect.message) {
                            is FavoritesMessage.RateLimited -> resources.getString(
                                R.string.favorites_err_rate_limited,
                                message.seconds,
                            )
                            else -> favoriteMessages[message].orEmpty()
                        },
                        // Every case here is a failure -- being rate-limited is a
                        // refusal, not an informational notice -- so none of them
                        // should read as something that merely happened.
                        tone = BannerTone.Error,
                    ),
                )
            }
        }
    }

    Scaffold(
        modifier = modifier,
        // No automatic insets.
        //
        // The app's Scaffold already reserves the bottom bar and the system
        // navigation area in `innerPadding`, and passes that down through the
        // NavHost's padding. Letting this one apply the window insets again counted
        // the navigation bar twice, which is what made the bar look taller here
        // than on Home.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
            onGoToPage = viewModel::goToPage,
            onRefresh = viewModel::refresh,
            onRetry = viewModel::retry,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        )
    }
}

@Composable
private fun FavoritesContent(
    uiState: FavoritesUiState,
    gridState: LazyGridState,
    onSignInClick: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect, cover: Any) -> Unit,
    onToggle: (Long) -> Unit,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onGoToPage: (Int) -> Unit,
    /** Pull-to-refresh: re-fetches the page the list is showing. */
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var pagerHeight by remember { mutableStateOf(PageBarDefaults.EstimatedHeight) }

    // Status-bar height in dp, read once per composition rather than applied as an
    // inset modifier: the value is needed as a *number* to combine with the pager's
    // height, and `windowInsetsPadding` cannot be mixed into a PaddingValues.
    val statusBarInset = with(density) {
        androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density).toDp()
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            // Signed out is not "no favourites" -- one is fixable by signing in, the
            // other is not, and showing the wrong one either hides a way forward or
            // is noise.
            !uiState.isSignedIn -> {
                Box(
                    Modifier.fillMaxSize().statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.Lock,
                        title = stringResource(R.string.favorites_signed_out_title),
                        description = stringResource(R.string.favorites_signed_out_desc),
                    )
                }
                FilledTonalButton(
                    onClick = onSignInClick,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                ) {
                    Text(stringResource(R.string.action_sign_in))
                }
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
                        title = stringResource(R.string.favorites_error_title),
                        description = uiState.error.message,
                        actionLabel = stringResource(R.string.action_retry),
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
                        title = stringResource(R.string.favorites_empty_title),
                        description = stringResource(R.string.favorites_empty_desc),
                    )
                }
            }

            else -> {
                // Only the populated grid is wrapped. The other branches are
                // centred messages with their own way forward -- a sign-in button,
                // a retry button -- and a pull over one of those would either
                // fight the centred content for the gesture or offer a second,
                // invisible way to do what the button already says.
                PullToRefresh(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = onRefresh,
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            // No pill on this screen, so the status-bar inset is
                            // the only thing kept at the top.
                            top = statusBarInset,
                            // The scaffold already reserves the bottom bar and the
                            // system navigation area, so only the pager needs extra
                            // room -- and it is the pager's *measured* footprint,
                            // not a constant.
                            bottom = pagerHeight + 12.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(uiState.galleries, key = { it.id }) { gallery ->
                            FavoriteCard(
                                gallery = gallery,
                                isUpdating = gallery.id in uiState.updatingIds,
                                onClick = { bounds, cover -> onGalleryClick(gallery.id, bounds, cover) },
                                onToggle = { onToggle(gallery.id) },
                            )
                        }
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
                    onGoToPage = onGoToPage,
                    onHeightChanged = { pagerHeight = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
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
    onClick: (Rect, Any) -> Unit,
    onToggle: () -> Unit,
) {
    Box {
        GalleryCard(gallery = gallery, onClick = onClick)

        FilledIconButton(
            onClick = onToggle,
            enabled = !isUpdating,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(32.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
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
                // because the user may have tapped by mistake and a second tap puts
                // it back.
                gallery.isFavorited -> Icon(
                    Icons.Filled.Favorite,
                    contentDescription = stringResource(R.string.favorites_cd_unfavorite),
                    modifier = Modifier.size(18.dp),
                )

                else -> Icon(
                    Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(R.string.favorites_cd_favorite),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * The failure notices, as text.
 *
 * The rate-limited case is not in the map: it embeds the server's own
 * `Retry-After`, which is only known per failure, so it is resolved at the call
 * site below.
 */
@Composable
private fun favoriteMessageTexts(): Map<FavoritesMessage, String> = mapOf(
    FavoritesMessage.SessionEnded to stringResource(R.string.favorites_err_session_ended),
    FavoritesMessage.Network to stringResource(R.string.favorites_err_network),
    FavoritesMessage.Server to stringResource(R.string.favorites_err_server),
    FavoritesMessage.Generic to stringResource(R.string.err_title_unknown),
)

