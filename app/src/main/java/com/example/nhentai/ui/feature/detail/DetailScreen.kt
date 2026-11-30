package com.example.nhentai.ui.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.GalleryPage
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind
import com.example.nhentai.ui.component.ErrorState
import com.example.nhentai.ui.feature.detail.components.TagChip
import com.example.nhentai.ui.navigation.shared.HeroCover
import com.example.nhentai.ui.navigation.shared.SharedGalleryTransition
import com.example.nhentai.ui.navigation.shared.rememberSharedGalleryTransition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gallery detail screen.
 *
 * Layout: a large cover with the title and quick actions, followed by metadata,
 * the tag chip list, the reader entry point and a related-gallery strip.
 */
@Composable
fun DetailRoute(
    onBack: () -> Unit,
    onReaderClick: (galleryId: Long, page: Int, offline: Boolean) -> Unit,
    onGalleryClick: (galleryId: Long) -> Unit,
    /** Opens a search for the tapped tag's own namespace and value. */
    onTagClick: (Tag) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val transition = rememberSharedGalleryTransition()

    // Do NOT clear the transition before popping. Clearing flips HeroCover's
    // `isShared` to false, which snaps the cover from its in-flight size straight
    // to the final size — a visible jolt right as the screen starts animating
    // away. The state is cleared once the destination has actually left, below.
    // Clear only after this destination is gone, so the next tap starts fresh.
    DisposableEffect(Unit) {
        onDispose { transition.clear() }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DetailEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(effect.message)
                is DetailEffect.OpenReader ->
                    onReaderClick(effect.galleryId, effect.page, effect.offline)
            }
        }
    }

    // The remembered page is mirrored into the view model continuously, not read
    // once on resume.
    //
    // The reader writes the new position from its own scope as it is torn down, and
    // returning here resumes this screen at the same moment. A single read on
    // resume therefore races that write and usually loses, leaving the button
    // showing the position from the *previous* visit. Observing the store instead
    // means whichever order the two happen in, the label ends up correct.
    LifecycleResumeEffect(viewModel) {
        viewModel.observeReadingProgress()
        onPauseOrDispose { }
    }

    Scaffold(
        modifier = modifier,
        // No top app bar: back is done with the system gesture, and the title is
        // already shown on the cover below the image, so repeating it here was
        // redundant.
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (uiState.detail != null) {
                // Both actions use the same circular FloatingActionButton so the
                // column reads as one stack. Mixing ExtendedFloatingActionButton
                // with SmallFloatingActionButton produced two different diameters.
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.hasPages) {
                        FloatingActionButton(
                            onClick = { viewModel.openReader() },
                            containerColor = if (uiState.resumePage != null) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                FloatingActionButtonDefaults.containerColor
                            },
                        ) {
                            // The label answers "where will this take me": a page
                            // number to continue from, a check once the last page
                            // was reached, and the book icon for a first read.
                            when {
                                uiState.isFinished -> Icon(
                                    imageVector = Icons.Filled.TaskAlt,
                                    contentDescription = "Finished reading",
                                )

                                uiState.resumePage != null -> Text(
                                    text = uiState.resumePage.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )

                                else -> Icon(
                                    imageVector = Icons.Outlined.MenuBook,
                                    contentDescription = "Read",
                                )
                            }
                        }
                    }

                    // Saving for offline reading sits between Read and the heart:
                    // it is a less frequent action than opening the gallery, and a
                    // more deliberate one than toggling a favourite.
                    if (uiState.hasPages) {
                        FloatingActionButton(
                            onClick = viewModel::download,
                            // Once every page is on disk there is nothing left to
                            // do, and a button that keeps looking actionable would
                            // just invite repeat taps.
                            containerColor = if (uiState.isDownloaded) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                FloatingActionButtonDefaults.containerColor
                            },
                        ) {
                            when {
                                uiState.isDownloadStarting -> CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = LocalContentColor.current,
                                )

                                else -> Icon(
                                    imageVector = if (uiState.isDownloaded) {
                                        Icons.Filled.DownloadDone
                                    } else {
                                        Icons.Outlined.Download
                                    },
                                    contentDescription = if (uiState.isDownloaded) {
                                        "Downloaded"
                                    } else {
                                        "Download for offline reading"
                                    },
                                )
                            }
                        }
                    }

                    FloatingActionButton(
                        onClick = viewModel::toggleFavorite,
                    ) {
                        if (uiState.isFavoriteUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = LocalContentColor.current,
                            )
                        } else {
                            // No custom tint: both buttons then inherit the same
                            // FloatingActionButton content colour, so the stack
                            // looks like one control group. Filled vs outlined is
                            // the only thing that signals the favourite state.
                            Icon(
                                imageVector = if (uiState.isFavorited) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = if (uiState.isFavorited) {
                                    "Remove from favorites"
                                } else {
                                    "Add to favorites"
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading && uiState.detail == null -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            uiState.error != null && uiState.detail == null -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    ErrorState(error = uiState.error!!, onRetry = viewModel::load)
                }
            }

            uiState.detail != null -> {
                DetailContent(
                    state = uiState,
                    transition = transition,
                    onToggleJapaneseTitle = viewModel::toggleJapaneseTitle,
                    onTagClick = onTagClick,
                    onGalleryClick = onGalleryClick,
                    onPageClick = onReaderClick,
                    // The cover deliberately starts at the very top of the screen,
                    // under the (translucent) status bar. Only the floating actions
                    // need the inset, and they are positioned by the scaffold.
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun DetailContent(
    state: DetailUiState,
    transition: SharedGalleryTransition,
    onToggleJapaneseTitle: () -> Unit,
    onTagClick: (Tag) -> Unit,
    onGalleryClick: (Long) -> Unit,
    onPageClick: (galleryId: Long, page: Int, offline: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = state.detail ?: return

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
    ) {
        CoverSection(
            detail = detail,
            displayTitle = state.displayTitle,
            canToggleJapanese = state.canToggleJapaneseTitle,
            onToggleJapaneseTitle = onToggleJapaneseTitle,
            transition = transition,
        )

        MetadataRow(detail = detail)

        if (detail.tags.isNotEmpty()) {
            TagSection(tags = detail.tags, onTagClick = onTagClick)
        }

        // Page previews, mirroring what the site shows on a gallery page. This is
        // the only place the reader is advertised besides the FAB, and it lets the
        // user judge the content before committing to opening it.
        if (detail.pages.isNotEmpty()) {
            PreviewSection(
                pages = detail.pages,
                onPageClick = { page -> onPageClick(detail.id, page.number, state.isOffline) },
            )
        }

        if (state.related.isNotEmpty()) {
            RelatedSection(related = state.related, onGalleryClick = onGalleryClick)
        }
    }
}

@Composable
private fun CoverSection(
    detail: GalleryDetail,
    displayTitle: String,
    canToggleJapanese: Boolean,
    onToggleJapaneseTitle: () -> Unit,
    transition: SharedGalleryTransition,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        // The cover animates from the tapped card's bounds when arriving from the
        // list, so the image reads as having opened up rather than appeared.
        HeroCover(
            transition = transition,
            galleryId = detail.id,
            imageUrl = detail.coverUrl,
            contentDescription = displayTitle,
            heightFraction = 4f / 3f,
            expandedCorner = 0.dp,
            collapsedCorner = 12.dp,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
                .padding(16.dp),
        ) {
            // Fixed light colours instead of theme colours: the text always sits
            // on a dark scrim over arbitrary artwork. `inverseOnSurface` resolved
            // to a dark grey in light mode, which made the title unreadable.
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = OnScrimPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (canToggleJapanese) {
                Text(
                    text = "Tap to switch language",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnScrimSecondary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable(onClick = onToggleJapaneseTitle),
                )
            }
        }
    }
}

/**
 * Horizontal strip of page thumbnails.
 *
 * Tapping a thumbnail opens the reader at that page, which is what the website
 * does and saves the user a scroll-to-start after previewing page 20.
 *
 * Sizing note: each cell is a fixed 96dp tall and takes its width from the page's
 * own aspect ratio, so portrait and spread pages both look correct and the strip
 * never leaves gaps. The decode is capped at [PREVIEW_DECODE_PX] using the same
 * reasoning as the grid cards — the source thumbnails are small and decoding
 * larger would only allocate pixels that do not exist.
 */
@Composable
private fun PreviewSection(
    pages: List<GalleryPage>,
    onPageClick: (GalleryPage) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Pages",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${pages.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = pages, key = { page -> page.number }) { page ->
                PageThumbnail(page = page, onClick = { onPageClick(page) })
            }
        }
    }
}

@Composable
private fun PageThumbnail(
    page: GalleryPage,
    onClick: () -> Unit,
) {
    // Clamped so an unusually tall page does not stretch the whole strip, and so
    // the width stays in a sensible range for spread pages.
    val ratio = page.heightToWidthRatio.coerceIn(0.5f, 2.0f)

    Box(
        modifier = Modifier
            .height(PREVIEW_HEIGHT)
            .width(PREVIEW_HEIGHT / ratio)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(page.thumbnailUrl)
                .size(PREVIEW_DECODE_PX)
                .crossfade(true)
                .build(),
            contentDescription = "Page ${page.number}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Page number, so the strip is usable for jumping to a specific page.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xCC000000))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        ) {
            Text(
                text = "${page.number}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFFFFFF),
            )
        }
    }
}

/** Height of a preview cell; the strip's height therefore never shifts. */
private val PREVIEW_HEIGHT = 96.dp

/** Decode bound for preview thumbnails, matching the grid cards' reasoning. */
private const val PREVIEW_DECODE_PX = 320

@Composable
private fun MetadataRow(detail: GalleryDetail) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        MetadataItem(label = "Pages", value = detail.pageCount.toString())
        MetadataItem(label = "Favorites", value = formatCount(detail.favoriteCount))
        MetadataItem(label = "Uploaded", value = formatDate(detail.uploadDateEpochSeconds))
        if (detail.scanlator.isNotBlank()) {
            MetadataItem(label = "Scanlator", value = detail.scanlator)
        }
    }
}

@Composable
private fun MetadataItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Tags, grouped by kind.
 *
 * One long horizontal strip hides the structure: on a gallery with sixty tags the
 * artist is somewhere in the middle and the language is unreachable without
 * scrolling past everything else. Grouping by kind and giving each group its own
 * wrapping row means the two or three tags someone actually looks for are visible
 * without any scrolling at all.
 *
 * Groups are ordered by how much they narrow down a gallery -- who made it, what
 * it parodies, who is in it -- with the free-form tags last, because those are the
 * numerous ones and the least useful as a starting point.
 */
@Composable
private fun TagSection(
    tags: List<Tag>,
    onTagClick: (Tag) -> Unit,
) {
    val grouped = tags
        .groupBy { it.type }
        .toList()
        .sortedBy { (kind, _) -> kind.displayOrder }

    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        grouped.forEach { (kind, groupTags) ->
            TagGroup(
                label = kind.label,
                tags = groupTags.sortedBy { it.name },
                onTagClick = onTagClick,
            )
        }
    }
}

/** One labelled group of tags, wrapping onto as many lines as it needs. */
@Composable
private fun TagGroup(
    label: String,
    tags: List<Tag>,
    onTagClick: (Tag) -> Unit,
) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tags.forEach { tag ->
                TagChip(tag = tag, onClick = { onTagClick(tag) })
            }
        }
    }
}

@Composable
private fun RelatedSection(
    related: List<Gallery>,
    onGalleryClick: (Long) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = "Related",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = related, key = { it.id }) { gallery ->
                RelatedCard(gallery = gallery, onClick = { onGalleryClick(gallery.id) })
            }
        }
    }
}

@Composable
private fun RelatedCard(
    gallery: Gallery,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .size(width = 120.dp, height = 200.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = gallery.thumbnailUrl,
            contentDescription = gallery.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Text(
            text = gallery.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Text colour for content drawn over the cover's dark scrim. */
private val OnScrimPrimary = Color(0xFFFFFFFF)

/** Secondary text over the same scrim. */
private val OnScrimSecondary = Color(0xCCFFFFFF)

private fun formatCount(count: Int): String = when {
    count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000f)
    count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000f)
    else -> count.toString()
}

private fun formatDate(epochSeconds: Long): String {
    if (epochSeconds <= 0) return "—"
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return formatter.format(Date(epochSeconds * 1000))
}
