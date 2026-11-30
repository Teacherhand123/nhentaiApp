package com.example.nhentai.ui.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.PageBar
import com.example.nhentai.ui.component.PageBarDefaults
import com.example.nhentai.ui.feature.home.CardOverlayPill
import com.example.nhentai.ui.feature.home.GalleryCard
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Downloads: the galleries saved for offline reading, and whatever is arriving.
 *
 * Built from the same parts as Favourites -- a two-column grid of [GalleryCard]s,
 * a badge in the top-right corner of each cover, and a scroll that drives the
 * bottom bar -- because it is the same kind of screen showing the same kind of
 * thing. The differences are where the list comes from (the filesystem, not an
 * endpoint) and that a card may be a download still in progress.
 *
 * No page bar. Everything here is local and bounded by what the user chose to
 * keep, so splitting it into server-style pages would add chrome for nothing.
 */
@Composable
fun DownloadsRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

    // Scroll drives the bottom bar, exactly as on Home and Favourites.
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
    // Guarded exactly as on Favourites, and seeded with the starting page so that
    // opening the screen is a no-op rather than a reset of a list already at the
    // top.
    var resetForPage by rememberSaveable { mutableStateOf(uiState.currentPage) }

    LaunchedEffect(uiState.currentPage) {
        if (resetForPage == uiState.currentPage) return@LaunchedEffect
        resetForPage = uiState.currentPage
        chrome.holdDuringProgrammaticScroll {
            gridState.scrollToItem(0)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DownloadsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        // No automatic insets; see the note on FavoritesRoute -- the app's own
        // Scaffold already reserves the bottom bar, and applying the insets twice
        // made the bar look taller here than on Home.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        DownloadsContent(
            uiState = uiState,
            gridState = gridState,
            onGalleryClick = onGalleryClick,
            onCancel = viewModel::cancel,
            onDelete = viewModel::delete,
            onResume = viewModel::resume,
            onRefresh = viewModel::refresh,
            onFirst = viewModel::goToFirstPage,
            onPrevious = viewModel::goToPreviousPage,
            onNext = viewModel::goToNextPage,
            onLast = viewModel::goToLastPage,
            onGoToPage = viewModel::goToPage,
            chrome = chrome,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        )
    }
}

@Composable
private fun DownloadsContent(
    uiState: DownloadsUiState,
    gridState: LazyGridState,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    onCancel: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRefresh: () -> Unit,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onGoToPage: (Int) -> Unit,
    chrome: ChromeVisibility,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    // The gallery the user has asked to delete, held until they confirm.
    //
    // Kept here rather than inside the card: the dialog outlives the card's
    // composition (the grid may scroll it away), and a dialog owned by a scrolled
    // item would disappear with it.
    var pendingDelete by remember { mutableStateOf<DownloadEntry?>(null) }

    pendingDelete?.let { entry ->
        DeleteDownloadDialog(
            entry = entry,
            onConfirm = {
                onDelete(entry.galleryId)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }

    // The bar's measured height, so the grid can leave room for it and the refresh
    // button can sit directly above it without a hard-coded offset.
    var pagerHeight by remember { mutableStateOf(PageBarDefaults.EstimatedHeight) }

    // A refresh starts from the top: the list is about to be rebuilt, and scrolling
    // to the first row makes it obvious that something happened.
    val scope = rememberCoroutineScope()

    // Status-bar height in dp, read as a number rather than applied as an inset
    // modifier, because it has to combine with the grid's own content padding.
    val statusBarInset = with(density) {
        WindowInsets.statusBars.getTop(density).toDp()
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (uiState.isEmpty) {
            Box(
                Modifier.fillMaxSize().statusBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    icon = Icons.Outlined.Download,
                    title = "No downloads yet",
                    description = "Open a gallery and tap the download button to save " +
                        "it for offline reading.",
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    // No pill on this screen, so the status-bar inset is the only
                    // thing kept at the top.
                    top = statusBarInset,
                    // Reserve the bar's measured footprint, plus room for the
                    // refresh button sitting above it, so the last row is not
                    // hidden behind either.
                    bottom = pagerHeight + REFRESH_BUTTON_BLOCK,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(uiState.entries, key = { it.galleryId }) { entry ->
                    DownloadCard(
                        entry = entry,
                        onClick = { bounds -> onGalleryClick(entry.galleryId, bounds) },
                        onCancel = { onCancel(entry.galleryId) },
                        onResume = { onResume(entry.galleryId) },
                        onRequestDelete = { pendingDelete = it },
                    )
                }
            }

            PageBar(
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                // Nothing is being fetched from anywhere; a page change is one
                // slice of an in-memory list and is instant.
                isLoading = false,
                onFirst = onFirst,
                onPrevious = onPrevious,
                onNext = onNext,
                onLast = onLast,
                onGoToPage = onGoToPage,
                onHeightChanged = { pagerHeight = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Above the page bar, and only while the bar is showing -- a refresh
        // button floating over the empty state would suggest there is something to
        // reload when there is not.
        if (!uiState.isEmpty) {
            FloatingActionButton(
                onClick = {
                    scope.launch {
                        chrome.holdDuringProgrammaticScroll { gridState.scrollToItem(0) }
                    }
                    onRefresh()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = PageBarDefaults.HorizontalInset,
                        bottom = pagerHeight + REFRESH_BUTTON_GAP,
                    )
                    .size(REFRESH_BUTTON_SIZE),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = "Rescan downloads",
                    modifier = Modifier.size(REFRESH_ICON_SIZE),
                )
            }
        }
    }
}

/**
 * One grid cell: a cover, a title, and a state badge in the corner.
 *
 * The body is the same [GalleryCard] the rest of the app uses, so a saved gallery
 * looks exactly like it did while browsing. What differs is the badge: a gallery
 * already on disk is marked as downloaded, while one still arriving shows how far
 * it has got.
 */
@Composable
private fun DownloadCard(
    entry: DownloadEntry,
    onClick: (Rect) -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onRequestDelete: (DownloadEntry) -> Unit,
) {
    Box {
        GalleryCard(
            gallery = entry.asGallery(),
            // The first saved page as the cover. It is the only image that is
            // certainly there once a download has started, which is the point of
            // this screen.
            coverFile = entry.coverFile,
            // Only a complete gallery can be opened: pushing the reader onto a
            // folder with pages still missing would show a half-empty book. An
            // incomplete card's badge is its cancel button, so that tap is routed
            // there instead of doing nothing.
            onClick = { bounds -> if (entry.isDownloaded) onClick(bounds) },
            // Deleting is a long press on the card itself, for every state --
            // finished, in flight, or interrupted. The corner badge belongs to
            // whatever the card is doing right now (resume, cancel), and deleting
            // is not that.
            onLongClick = { onRequestDelete(entry) },
            // Space taken on disk, beside the page count. Both figures describe
            // the same gallery, so they belong in the same corner rather than one
            // of them being banished to the caption.
            trailingBadges = {
                if (entry.totalBytes > 0) {
                    CardOverlayPill(text = formatBytes(entry.totalBytes))
                }
            },
        )

        when {
            entry.isDownloaded -> {
                DownloadedBadge(
                    modifier = Modifier.align(Alignment.TopEnd).padding(BADGE_INSET),
                )
            }

            entry.isResumable -> {
                // An interrupted download. The badge offers to pick it up again,
                // because that is the only thing this card can do that the others
                // cannot -- the pages are already there, only the rest is missing.
                ResumableBadge(
                    fraction = entry.fraction,
                    onClick = onResume,
                    modifier = Modifier.align(Alignment.TopEnd).padding(BADGE_INSET),
                )
            }

            else -> {
                DownloadingBadge(
                    fraction = entry.fraction,
                    isCountKnown = entry.isCountKnown,
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.TopEnd).padding(BADGE_INSET),
                )
            }
        }
    }
}

/**
 * Confirms before a download is thrown away.
 *
 * There is no undo here, unlike a favourite: the pages took real time and real
 * bandwidth to fetch, and getting them back means downloading the gallery again.
 * The size is shown because "free up space" is the reason most people delete,
 * and the number is the only thing that says whether it is worth it.
 */
@Composable
private fun DeleteDownloadDialog(
    entry: DownloadEntry,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete download?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append("${entry.pageCount} pages")
                        if (entry.totalBytes > 0) {
                            append(" · ${formatBytes(entry.totalBytes)} will be freed")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "You will need to download it again to read it offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Corner badge for a download that was interrupted.
 *
 * A play arrow over the partial ring: the ring says how much is already saved, the
 * arrow says the rest can still be fetched. Tapping resumes from where it stopped --
 * the worker skips pages already on disk, so nothing is downloaded twice.
 *
 * Deleting one of these is deliberately harder than tapping here: the section is on
 * the card body itself, and this corner belongs to the action the user is most
 * likely to want.
 */
@Composable
private fun ResumableBadge(
    fraction: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        label = "resume-progress",
    )

    Box(
        modifier = modifier.size(BADGE_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { animated },
            modifier = Modifier.size(BADGE_SIZE),
            strokeWidth = 3.dp,
            // Muted, not the primary colour an active download uses: this is an
            // invitation to continue, not work in progress.
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
        )

        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(BADGE_SIZE),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.secondary,
            ),
        ) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Resume download",
                modifier = Modifier.size(BADGE_ICON_SIZE),
            )
        }
    }
}

/**
 * Corner badge for a gallery that is fully on disk.
 *
 * A done-arrow, and nothing more: it reports state and has no action. Deleting is a
 * long press on the card, the same gesture as on the other two states, so the badge
 * never has to mean something different depending on how far a download got.
 */
@Composable
private fun DownloadedBadge(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(BADGE_SIZE)
            .clip(RoundedCornerShape(BADGE_SIZE / 2))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.DownloadDone,
            contentDescription = "Downloaded",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(BADGE_ICON_SIZE),
        )
    }
}

/**
 * Corner badge for a download in flight.
 *
 * A determinate ring once the coordinator has published a page count, and an
 * indeterminate spinner before that -- the gallery's detail has not been fetched
 * yet, so there is no denominator to draw a ring against. The page figure is
 * drawn as a number when it is known, since a ring on a small card is not precise
 * enough to tell 20% from 30%.
 *
 * Sits in the same corner as [DownloadedBadge] so the card does not shift when
 * the download finishes.
 */
@Composable
private fun DownloadingBadge(
    fraction: Float,
    isCountKnown: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Animated so consecutive page arrivals read as continuous motion rather
    // than a ring that jumps.
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        label = "download-progress",
    )

    Box(
        modifier = modifier.size(BADGE_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        if (isCountKnown) {
            CircularProgressIndicator(
                progress = { animated },
                modifier = Modifier.size(BADGE_SIZE),
                strokeWidth = 3.dp,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(BADGE_SIZE),
                strokeWidth = 3.dp,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
        }

        // The whole badge is the cancel target rather than only the ring, whose
        // stroke is far too thin to aim at on a grid cell.
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(BADGE_SIZE),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Cancel download",
                modifier = Modifier.size(BADGE_ICON_SIZE),
            )
        }
    }
}

/**
 * Adapts one entry to the plain [Gallery] a [GalleryCard] draws.
 *
 * The card knows about galleries, not downloads, so an entry is projected onto
 * the same shape. The corner page pill the card normally draws is what shows the
 * page count here, which is why a downloading entry reports its current count
 * instead of its target.
 */
private fun DownloadEntry.asGallery(): Gallery = Gallery(
    id = galleryId,
    title = title,
    japaneseTitle = null,
    thumbnailUrl = thumbnailUrl,
    thumbnailWidth = 250,
    thumbnailHeight = 350,
    pageCount = downloadedPages,
    favoriteCount = 0,
    tagIds = emptyList(),
    isBlacklisted = false,
)

/**
 * Human-readable size.
 *
 * Binary units, matching what a file manager shows, so the number the user sees
 * on a card agrees with the one they see when they go looking for the folder.
 */
private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

private val BADGE_SIZE = 30.dp
private val BADGE_INSET = 6.dp
private val BADGE_ICON_SIZE = 16.dp

/** Diameter of the refresh button. A little smaller than the detail screen's FABs. */
private val REFRESH_BUTTON_SIZE = 48.dp

private val REFRESH_ICON_SIZE = 22.dp

/** Gap between the refresh button and the top edge of the page bar. */
private val REFRESH_BUTTON_GAP = 12.dp

/**
 * Space the grid reserves below the page bar for the refresh button.
 *
 * The button sits *above* the bar, so the content padding has to skip both or the
 * last row ends up behind one of them.
 */
private val REFRESH_BUTTON_BLOCK = REFRESH_BUTTON_SIZE + REFRESH_BUTTON_GAP
