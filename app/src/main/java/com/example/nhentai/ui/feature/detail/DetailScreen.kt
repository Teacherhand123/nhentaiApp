package com.example.nhentai.ui.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.nhentai.R
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.GalleryDetail
import com.example.nhentai.domain.model.GalleryPage
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.ui.common.displayLabel
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerTone
import com.example.nhentai.ui.component.ErrorState
import com.example.nhentai.ui.component.LocalBannerQueue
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
    val transition = rememberSharedGalleryTransition()

    // Do NOT clear the transition before popping. Clearing flips HeroCover's
    // `isShared` to false, which snaps the cover from its in-flight size straight
    // to the final size — a visible jolt right as the screen starts animating
    // away. The state is cleared once the destination has actually left, below.
    // Clear only after this destination is gone, so the next tap starts fresh.
    DisposableEffect(Unit) {
        onDispose { transition.clear() }
    }

    // The app-wide queue rather than one owned by this screen. The detail screen's
    // own corners are spoken for -- the floating buttons sit bottom-right and the
    // cover runs to the top -- so a notice belongs on the shared host with every
    // other screen's.
    val banners = LocalBannerQueue.current

    val detailMessages = detailMessageTexts()
    LaunchedEffect(viewModel, detailMessages, banners) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DetailEffect.ShowMessage -> banners.show(
                    BannerMessage(
                        text = detailMessages[effect.message]
                            // `FromError` carries the server's own sentence rather
                            // than a resource key; it is the case this screen has
                            // nothing more specific to say about, so the raw
                            // message is the honest answer. Everything else is in
                            // the map.
                            ?: (effect.message as? DetailMessage.FromError)?.error?.message
                                .orEmpty(),
                        // Favouriting or downloading was refused, or the request
                        // failed. Nothing here is a success.
                        tone = BannerTone.Error,
                    ),
                )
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
        floatingActionButton = {
            if (uiState.detail != null) {
                // Both actions use the same circular FloatingActionButton so the
                // column reads as one stack. Mixing ExtendedFloatingActionButton
                // with SmallFloatingActionButton produced two different diameters.
                //
                // `shape = CircleShape` on every one: Material 3's default FAB is a
                // rounded square (a 16dp squircle), which read as three mismatched
                // chips stacked in the corner rather than as a set of round
                // controls. The circle matches the app's other floating controls --
                // the round search and filter buttons on Home, and the page bar's
                // capsule.
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.hasPages) {
                        FloatingActionButton(
                            onClick = { viewModel.openReader() },
                            shape = CircleShape,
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
                                    contentDescription = stringResource(R.string.detail_cd_finished),
                                )

                                uiState.resumePage != null -> Text(
                                    text = uiState.resumePage.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )

                                else -> Icon(
                                    imageVector = Icons.Outlined.MenuBook,
                                    contentDescription = stringResource(R.string.detail_cd_read),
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
                            shape = CircleShape,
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
                                        stringResource(R.string.detail_cd_downloaded)
                                    } else {
                                        stringResource(R.string.detail_cd_download)
                                    },
                                )
                            }
                        }
                    }

                    FloatingActionButton(
                        onClick = viewModel::toggleFavorite,
                        shape = CircleShape,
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
                                    stringResource(R.string.detail_cd_unfavorite)
                                } else {
                                    stringResource(R.string.detail_cd_favorite)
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
                LoadingCover(transition = transition)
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

/**
 * What the detail screen shows while its data is still on the way.
 *
 * Just the cover.
 *
 * # Why not a spinner
 *
 * A centred progress indicator is the one thing on this screen that has nothing
 * to do with a gallery: it appears at the middle of an empty page, announces
 * nothing about what is coming, and -- because the real content then lays itself
 * out around it -- makes the layout jump into place afterwards. It also competes
 * with the shared-element animation that is already running: the card is growing
 * into this screen at the very moment the spinner appears in the middle of it.
 *
 * # Why the cover is available at all
 *
 * The grid already decoded and cached this exact image, and the tap handed the
 * source over in [SharedGalleryTransition.coverSource]. Re-issuing that request
 * hits the memory cache, so there is no network wait and nothing to observe --
 * the cover is simply there, at the card's geometry, and [HeroCover] grows it into
 * the final box while the request for the gallery's own detail runs alongside.
 *
 * The rest of the page is left blank rather than drawn as placeholder blocks. It
 * arrives within the same moment in practice, and a page of grey rectangles is a
 * bigger visual event than the brief emptiness it covers.
 *
 * # The fallback
 *
 * Asked for without a source -- a deep link, or a tap that carried no cover --
 * this is a plain dark background, which is what the detail screen sits on anyway.
 * Nothing indicates progress in that case, on the grounds that a cover appearing
 * is a better "it loaded" signal than a spinner vanishing.
 */
@Composable
private fun LoadingCover(transition: SharedGalleryTransition) {
    val galleryId = transition.galleryId
    val cover = transition.coverSource

    if (galleryId != null && cover != null) {
        HeroCover(
            transition = transition,
            galleryId = galleryId,
            imageSource = cover,
            contentDescription = null,
            heightFraction = 4f / 3f,
            expandedCorner = 0.dp,
            collapsedCorner = 12.dp,
        )
    } else {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
}

@Composable
private fun DetailContent(
    state: DetailUiState,
    transition: SharedGalleryTransition,
    onToggleJapaneseTitle: () -> Unit,
    onTagClick: (Tag) -> Unit,
    onGalleryClick: (Long) -> Unit,
    /** Opens the reader at a specific page, from the preview strip. */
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
            coverFile = state.coverFile,
        )

        MetadataRow(detail = detail)

        if (detail.tags.isNotEmpty()) {
            TagSection(tags = detail.tags, onTagClick = onTagClick)
        }

        if (detail.pages.isNotEmpty()) {
            PreviewSection(
                pages = detail.pages,
                // Built from disk for a downloaded gallery and from the CDN for a
                // streamed one. Resolved by the view model: which file backs a
                // page is the same question the reader answers, so the rule lives
                // in one place.
                pageFiles = state.pageFiles,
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
    /** The first page on disk, preferred over the CDN cover when present. */
    coverFile: java.io.File?,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        // The cover animates from the tapped card's bounds when arriving from the
        // list, so the image reads as having opened up rather than appeared.
        //
        // A downloaded gallery is drawn from its first page on disk. That is the
        // same file the downloads grid used for its card, so the image does not
        // change between tapping a card and landing here, and it is the only
        // source guaranteed to exist when the screen was opened offline.
        HeroCover(
            transition = transition,
            galleryId = detail.id,
            imageSource = coverFile ?: detail.coverUrl,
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
                    text = stringResource(R.string.detail_switch_language),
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
 * Tapping a thumbnail opens the reader at that page, which saves a scroll-to-start
 * after previewing page 20.
 *
 * # Where the images come from
 *
 * A downloaded gallery draws its thumbnails from the page files themselves; a
 * streamed one uses the thumbnail URLs the API returned. [pageFiles] decides
 * which, and it is resolved by the same rule the reader uses -- so what the strip
 * shows and what opening it shows cannot disagree.
 *
 * The offline thumbnails are full pages rather than thumbnails, decoded down to
 * the cell's height. That costs more per image than a CDN thumbnail would, but it
 * is a local file read with no network wait, and the strip composes only what is
 * on screen.
 *
 * # Only the first [PREVIEW_LIMIT] pages
 *
 * The strip is a preview, not a contact sheet. It used to draw every page in the
 * gallery, which for a long one meant one thumbnail request per page queued on
 * entry, all competing with the cover the user was actually waiting for. Two dozen
 * is more than anyone swipes through before opening the gallery, and the header
 * keeps showing the real page count so nothing is hidden -- the number above the
 * strip describes the gallery, not the cells below it.
 *
 * # Sizing
 *
 * Each cell is a fixed [PREVIEW_HEIGHT] tall and takes its width from the page's
 * own aspect ratio, so portrait and spread pages both look right and the strip
 * never leaves gaps. Decoding is capped at [PREVIEW_DECODE_PX] for the same reason
 * the grid cards cap theirs -- the source thumbnails are small, and asking for more
 * only allocates pixels that do not exist.
 */
@Composable
private fun PreviewSection(
    pages: List<GalleryPage>,
    /** Page number to the file backing it; empty when streaming. */
    pageFiles: Map<Int, java.io.File>,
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
                text = stringResource(R.string.detail_section_pages),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                // The gallery's own page count, not the number of cells below:
                // a 180-page gallery shows 24 thumbnails and must still say 180.
                text = pages.size.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Only the first [PREVIEW_LIMIT] pages are drawn.
            //
            // The strip is a preview, not a contact sheet: past a couple of dozen
            // cells it is wider than anyone will swipe, and every one of them is an
            // image decode measured against the detail screen's whole scroll cost.
            // A 200-page gallery would otherwise queue 200 thumbnail requests on
            // entry, competing with the cover the user is actually looking at.
            //
            // Nothing is lost by stopping: the reader is one tap away and the page
            // counter in the header still carries the real total.
            items(
                items = pages.take(PREVIEW_LIMIT),
                key = { page -> page.number },
            ) { page ->
                PageThumbnail(
                    page = page,
                    // The file wins whenever there is one: this strip and the
                    // reader resolve a page the same way, so a page previewed here
                    // is the image that opens.
                    image = pageFiles[page.number] ?: page.thumbnailUrl,
                    onClick = { onPageClick(page) },
                )
            }
        }

        // Says why the strip stops, and only when it actually did.
        //
        // Without this the row simply ends, which reads as the gallery having
        // fewer pages than the count in the header claims -- the two numbers look
        // like they disagree. The note is shown only for galleries longer than the
        // cap: "only the first 24 pages are previewed" under a 9-page gallery would
        // invent a limitation that is not in effect.
        if (pages.size > PREVIEW_LIMIT) {
            Text(
                text = stringResource(R.string.detail_preview_limit, PREVIEW_LIMIT),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun PageThumbnail(
    page: GalleryPage,
    image: Any,
    onClick: () -> Unit,
) {
    // Clamped so an unusually tall page does not stretch the whole strip, and so
    // the width stays sensible for spread pages.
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
                .data(image)
                .size(PREVIEW_DECODE_PX)
                .crossfade(true)
                .build(),
            contentDescription = stringResource(R.string.detail_cd_page_number, page.number),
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
                text = page.number.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFFFFFF),
            )
        }
    }
}

/**
 * How many pages the strip draws.
 *
 * Two dozen fits roughly one screen-and-a-half of swiping at [PREVIEW_HEIGHT],
 * which is as far as anyone previews before opening the gallery. The cap exists
 * because the cost is per-cell and paid on entry: each cell is an image decode, and
 * a long gallery would otherwise request one per page before the cover had even
 * settled.
 */
private const val PREVIEW_LIMIT = 24

/**
 * Height of a preview cell; the strip's height therefore never shifts.
 *
 * At 150dp a portrait page is about 106dp wide, so two and a half cells share a
 * phone screen -- large enough to recognise a page, which is the only thing this
 * strip is for. It was 96dp, where a cell was too small to tell one page from the
 * next and the strip read as a row of coloured slivers.
 */
private val PREVIEW_HEIGHT = 150.dp

/**
 * Decode bound for preview thumbnails, matching the grid cards' reasoning.
 *
 * Raised with the cell height: a 150dp cell on a 3x display is ~450px, and asking
 * Coil for less than that would upscale a bitmap that was correctly downsampled
 * for the old 96dp cell. The bound is the widest a cell gets -- a spread page --
 * so a portrait page still decodes at the same size it draws.
 */
private const val PREVIEW_DECODE_PX = 480

@Composable
private fun MetadataRow(detail: GalleryDetail) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        MetadataItem(
            label = stringResource(R.string.detail_meta_pages),
            value = detail.pageCount.toString(),
        )
        MetadataItem(
            label = stringResource(R.string.detail_meta_favorites),
            value = formatCount(detail.favoriteCount),
        )
        MetadataItem(
            label = stringResource(R.string.detail_meta_uploaded),
            value = formatDate(detail.uploadDateEpochSeconds),
        )
        if (detail.scanlator.isNotBlank()) {
            MetadataItem(
                label = stringResource(R.string.detail_meta_scanlator),
                value = detail.scanlator,
            )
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
                label = kind.displayLabel(),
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
            text = stringResource(R.string.detail_section_related),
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

/**
 * The upload date, ordered the way the selected language orders dates.
 *
 * Pinned to `Locale.US` until now, which produced `2024-03-05` under every
 * language -- an ISO timestamp rather than a date anyone reads. The locale is
 * taken from the composition instead, so the Chinese build renders the same day
 * the way a Chinese reader expects it.
 */
@Composable
private fun formatDate(epochSeconds: Long): String {
    if (epochSeconds <= 0) return "—"
    val locale = LocalConfiguration.current.locales[0]
    val formatter = SimpleDateFormat("yyyy-MM-dd", locale)
    return formatter.format(Date(epochSeconds * 1000))
}

/**
 * The notices this screen can show, as text.
 *
 * Resolved as a whole map during composition so a notice arriving mid-rebuild
 * still comes out in one language. [DetailMessage.FromError] is not in the map: it
 * carries its own sentence, which is server-authored and not translateable -- see
 * the note on that case.
 */
@Composable
private fun detailMessageTexts(): Map<DetailMessage, String> = mapOf(
    DetailMessage.SignInRequired to stringResource(R.string.detail_err_sign_in_required),
    DetailMessage.FavoriteUnauthorized to
        stringResource(R.string.detail_err_favorite_unauthorized),
    DetailMessage.FavoriteRateLimited to
        stringResource(R.string.detail_err_favorite_rate_limited),
    DetailMessage.FavoriteGeneric to stringResource(R.string.detail_err_favorite_generic),
    DetailMessage.DownloadUnreachable to stringResource(R.string.detail_err_download_unreachable),
    DetailMessage.DownloadGeneric to stringResource(R.string.detail_err_download_generic),
)
