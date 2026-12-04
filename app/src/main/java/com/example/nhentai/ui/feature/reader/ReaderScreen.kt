package com.example.nhentai.ui.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.app.Activity
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.nhentai.R
import com.example.nhentai.data.preferences.ReaderPreferences
import com.example.nhentai.domain.model.GalleryPage
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerTone
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.component.ErrorState
import com.example.nhentai.ui.component.LocalBannerQueue
import com.example.nhentai.ui.common.LocalStatusBarScrimState

/**
 * Full-screen reader.
 *
 * Layout is a [HorizontalPager] over the page list. Each page draws its image
 * into a box whose aspect ratio comes from the API's `width`/`height`, so the
 * viewport never resizes as images arrive — that is what keeps a fast flick
 * through a long gallery from stuttering.
 *
 * Memory: only `beyondBoundsPageCount` pages are composed at once, and each
 * decode is capped at the viewport width. A 10,000-page gallery therefore costs
 * the same as a 10-page one.
 */
@Composable
fun ReaderRoute(
    modifier: Modifier = Modifier,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // The app-wide queue rather than a host inside this screen.
    //
    // The reader used to own a SnackbarHost parked 72dp above the bottom edge, in
    // a Box that also holds the page indicator -- two notices competing for the
    // same corner, and both over artwork where a translucent bar is hard to read.
    // The shared host drops its banner in from the top instead, clear of the page
    // indicator and of the reader's own chrome.
    val banners = LocalBannerQueue.current

    // The one failure this screen can report itself. Static per composition, so
    // it follows the selected language rather than the one in force when the
    // message was created.
    val readerMessage = stringResource(R.string.reader_err_download_gone)
    LaunchedEffect(viewModel, readerMessage, banners) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ReaderEffect.ShowMessage -> banners.show(
                    BannerMessage(
                        text = readerMessage,
                        // The downloaded pages are gone from disk; there is
                        // nothing here the reader can recover from by waiting.
                        tone = BannerTone.Error,
                    ),
                )
            }
        }
    }

    // Hides the system bars while immersive, and — the part that matters — puts
    // them back on the way out.
    //
    // The bars belong to the *activity's window*, not to this screen, so nothing
    // about leaving the reader restores them by itself. `DisposableEffect` is what
    // makes the restoration guaranteed: it runs on dispose, which covers the back
    // gesture, a pop, and the whole reader being torn down together. Without that
    // the app would come back from a gallery with no status bar and a bottom
    // navigation that draws under the gesture handle.
    SystemBarsVisibility(hidden = uiState.isImmersive)

    // The scrim too.
    //
    // `StatusBarScrim` is drawn at the root for every screen, so hiding the bars
    // alone left a 45% black band across the top of the artwork -- a tint with
    // nothing behind it to tint. It exists to keep the clock readable; with no
    // clock, it is only a smear.
    //
    // The scrim is a sibling of this destination, not an ancestor, so the claim
    // has to travel through a shared holder rather than downwards. See
    // [StatusBarScrimState] for what goes wrong with the obvious approach.
    val scrimState = LocalStatusBarScrimState.current
    if (uiState.isImmersive) scrimState.HiddenWhileComposed()

    when {
        uiState.isLoading && !uiState.hasPages -> {
            Box(
                modifier = modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        uiState.isDownloadMissing && !uiState.hasPages -> {
            Box(
                modifier = modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                // The same empty state the network failures use, but built from a
                // resource: the pages are gone from disk, which is not a server
                // error and has a fixed explanation.
                EmptyState(
                    icon = Icons.Outlined.Delete,
                    title = stringResource(R.string.reader_err_download_gone),
                    description = null,
                )
            }
        }

        uiState.error != null && !uiState.hasPages -> {
            Box(
                modifier = modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                ErrorState(
                    error = uiState.error!!,
                    onRetry = viewModel::load,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }

        uiState.hasPages -> {
            ReaderContent(
                state = uiState,
                onPageChanged = viewModel::onPageChanged,
                onToggleImmersive = viewModel::toggleImmersive,
                preferences = viewModel.preferences,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun ReaderContent(
    state: ReaderUiState,
    onPageChanged: (Int) -> Unit,
    onToggleImmersive: () -> Unit,
    preferences: ReaderPreferences,
    modifier: Modifier = Modifier,
) {
    // Continuous scroll rather than a snapping pager.
    //
    // A pager forces one page per swipe, which fights the reader: tall pages need
    // more than a flick and short ones feel sluggish. A list scrolls like a web
    // page and lets each page take exactly the height its aspect ratio asks for.
    val listState = rememberLazyListState(
        // Start at the requested page. `firstVisibleItemIndex` is enough because
        // every page starts at scroll offset 0.
        initialFirstVisibleItemIndex = state.currentIndex,
    )

    // Track the page the user is actually looking at: the one occupying the most
    // of the viewport, not simply the first one whose top edge is visible.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val viewport = info.viewportStartOffset..info.viewportEndOffset
            info.visibleItemsInfo.maxByOrNull { item ->
                // Intersection height of this item with the viewport.
                (minOf(item.offset + item.size, viewport.last) - maxOf(item.offset, viewport.first))
                    .coerceAtLeast(0)
            }?.index
        }.collect { index ->
            if (index != null) onPageChanged(index)
        }
    }

    // Warm the disk cache for the page ahead so scrolling does not wait on the
    // network. See [PagePrefetcher] for why this targets disk, not memory.
    PagePrefetcher(
        pages = state.pages,
        currentIndex = state.currentIndex,
        preferences = preferences,
    )

    // Zoom belongs to the whole canvas, not to one page.
    //
    // Scaling a single page inside the list makes that one image swell in place
    // while its neighbours stay put, which does not match how a reader is used --
    // the user expects the whole strip of artwork to be pulled closer. So the
    // transform is applied to the content layer as a whole and the pages are
    // simply whatever the LazyColumn happens to be showing.
    //
    // All three of these are plain `mutableStateOf` read *only* inside lambda
    // callbacks (graphicsLayer's block, the gesture loop). Reading them there does
    // not subscribe the composition to them, so changing scale or offset during a
    // drag re-draws the layer without recomposing -- and, crucially, without
    // rebuilding the `pointerInput` node that is currently handling that drag. An
    // earlier version derived `isZoomed` in composition and passed it to
    // `userScrollEnabled`, which recomposed on the first pinch frame and tore down
    // the in-flight gesture; that is what made one-finger panning after a zoom
    // silently stop working.
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    val containerSizeState = remember { mutableStateOf(IntSize.Zero) }

    /**
     * Keeps the panned content inside the viewport.
     *
     * Everything here is in screen pixels. Scaling happens around the layer's
     * centre, so on screen the content grows by `size * scale` and overflows the
     * viewport by `size * (scale - 1)` in total -- half of that on each side is
     * how far the centre may travel before an edge of the content would pull away
     * from the corresponding edge of the screen.
     *
     * Each axis derives its allowance from its own measured size and the current
     * scale, so the limit always matches what is actually on screen. No pixel
     * count is hard-coded, and because both axes use the same formula (half the
     * scale-induced overflow) a drag of the same length moves the content the same
     * distance in either direction.
     */
    fun clampOffset(raw: Offset): Offset {
        val currentScale = scaleState.floatValue
        val size = containerSizeState.value
        if (currentScale <= 1f || size.width == 0 || size.height == 0) return Offset.Zero

        val slackX = size.width * (currentScale - 1f) / 2f
        val slackY = size.height * (currentScale - 1f) / 2f
        return Offset(
            raw.x.coerceIn(-slackX, slackX),
            raw.y.coerceIn(-slackY, slackY),
        )
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSizeState.value = it }
                .graphicsLayer {
                    // Read through the State objects so the layer re-draws when they
                    // change, without recomposing this subtree.
                    //
                    // The scale is applied around the layer's centre (the default
                    // transform origin). `translationX/Y` are in the layer's *own*
                    // coordinate space, and that space is scaled -- so a translation
                    // of N px lands N * scale px on screen. `offsetState` holds the
                    // figure in screen pixels, which is what the user's finger
                    // produced, so it has to be divided back out here. Without this
                    // the content slides further than the finger moved, and by an
                    // amount that changes with the zoom level.
                    val s = scaleState.floatValue
                    scaleX = s
                    scaleY = s
                    translationX = offsetState.value.x / s
                    translationY = offsetState.value.y / s
                }
                // Gesture split between scrolling and zooming.
                //
                // At 1x a single finger belongs to the LazyColumn: this handler looks
                // at the event but never consumes it, so the list scrolls as usual.
                // Once a second finger lands, or the canvas is already zoomed, this
                // handler owns the gesture and consumes it -- the list must not also
                // react, which is why it is never given the option to scroll while
                // zoomed (see the `userScrollEnabled` note on LazyColumn below).
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitFirstDown(requireUnconsumed = false)
                            var owning = false
                            var pastTouchSlop = false

                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                // Read the *live* scale. A pinch that just finished has
                                // to be visible here, otherwise the next one-finger drag
                                // still believes the canvas is at 1x and hands the
                                // gesture back to the list instead of panning.
                                val zoomed = scaleState.floatValue > 1f

                                // A second finger always takes over as a zoom; while
                                // zoomed, a single finger pans the canvas in either
                                // direction.
                                if (!owning && (pressedCount >= 2 || zoomed)) {
                                    owning = true
                                }

                                if (owning) {
                                    // calculatePan() already yields the centroid delta of
                                    // whichever pointers are down, so with one finger it
                                    // is that finger's drag and with two it is the pinch
                                    // midpoint. Both cases pan the canvas.
                                    val panChange = event.calculatePan()
                                    val zoomChange = if (pressedCount >= 2) {
                                        event.calculateZoom()
                                    } else {
                                        1f
                                    }

                                    if (!pastTouchSlop) {
                                        val zoomMotion = abs(1 - zoomChange) * size.width
                                        val panMotion = panChange.getDistance()
                                        if (zoomMotion > viewConfiguration.touchSlop ||
                                            panMotion > viewConfiguration.touchSlop
                                        ) {
                                            pastTouchSlop = true
                                        }
                                    }

                                    if (pastTouchSlop) {
                                        val nextScale = (scaleState.floatValue * zoomChange)
                                            .coerceIn(MIN_ZOOM, MAX_ZOOM)
                                        scaleState.floatValue = nextScale
                                        offsetState.value = clampOffset(
                                            if (nextScale <= 1f) {
                                                Offset.Zero
                                            } else {
                                                offsetState.value + panChange
                                            },
                                        )
                                        // Consume so the list underneath cannot also
                                        // treat this drag as a scroll.
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // A hairline gap between pages so one page's bottom edge is visually
                // distinguishable from the next page's top edge. Without it two
                // consecutive light pages read as a single continuous image.
                verticalArrangement = Arrangement.spacedBy(PAGE_GAP),
                // Note: scrolling is NOT switched off while zoomed. Driving
                // `userScrollEnabled` from the zoom state would recompose this
                // subtree the moment a pinch begins, which tears down the gesture
                // node mid-drag and is what broke panning before. The outer handler
                // already consumes the drag once it is zoomed, and a scroll
                // container ignores pointer changes that arrive already consumed.
            ) {
                items(
                    items = state.pages,
                    key = { page -> page.number },
                ) { page ->
                    ReaderPageContent(
                        page = page,
                        onTap = onToggleImmersive,
                    )
                }
            }
        }

        // Chrome: page indicator at the bottom, title at the top. Both disappear
        // in immersive mode so the artwork is unobstructed.
        AnimatedVisibility(
            visible = !state.isImmersive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            PageIndicator(
                label = state.pageLabel,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }

        // The dim mask, above the artwork but below the chrome.
        //
        // Placed after the content Box and before the page indicator so the
        // indicator keeps its full contrast: dimming the one piece of text on
        // screen would make the reader darker but not more readable. The mask
        // covers the viewport rather than each page, so zooming and panning do
        // not open an undimmed strip at the edges -- the page is clipped to a
        // solid black canvas anyway, so there is nothing there to preserve.
        if (state.dimEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // No pointer input: a tap has to reach the page underneath,
                    // or immersive mode could not be toggled while dimmed.
                    .background(Color.Black.copy(alpha = DIM_ALPHA)),
            )
        }
    }
}

/**
 * A single page, filling the screen width.
 *
 * The box's height is derived from the page's own aspect ratio, so the correct
 * amount of space is reserved *before* the image decodes. Without it every page
 * would start at zero height and the list would jump as images arrived — which
 * on a long gallery reads as continuous stutter.
 *
 * Zoom is handled by the parent as a single transform over the whole content
 * layer -- see [ReaderContent]. This composable deliberately knows nothing about
 * scale; it only has to draw one page at its own aspect ratio and report taps.
 */
@Composable
private fun ReaderPageContent(
    page: ReaderPage,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    // Decode at screen width, not at the source resolution. nhentai pages are
    // ~1600 px wide, which as ARGB_8888 costs ~11 MB per page; left uncapped that
    // fills the memory cache in a handful of pages and turns every scroll into a
    // GC pause. Requesting an explicit size makes Coil downsample during decode,
    // so one page costs ~3 MB at this screen's width instead.
    val decodeWidthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.roundToPx()
    }

    AsyncImage(
        model = ImageRequest.Builder(context)
            // Either a downloaded File or the network URL; see [ReaderPage.source].
            .data(page.source)
            .size(decodeWidthPx)
            .crossfade(true)
            .build(),
        contentDescription = stringResource(R.string.reader_cd_page_number, page.number),
        // Fit, not FillWidth: the box already has the page's exact proportions,
        // so Fit maps the bitmap onto it 1:1 with no cropping. FillWidth would
        // still work here, but Fit is the honest description of what happens and
        // stays correct if the box ratio is ever slightly off.
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(wordAspectRatio(page))
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() })
            },
    )
}

/** Zoom limits for a page. */
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 3f

/**
 * Opacity of the dim mask drawn over the artwork, when enabled.
 *
 * 45% black: enough to take the glare off a white page in a dark room, and light
 * enough that the drawing underneath is still legible. Anything above roughly 60%
 * starts to crush the line art rather than soften it.
 *
 * A constant rather than a user setting -- one switch, one amount. A slider here
 * would mean the choice has to be made in the dark it exists for.
 */
private const val DIM_ALPHA = 0.45f

/**
 * Width-to-height ratio, as `Modifier.aspectRatio` expects it.
 *
 * [ReaderPage.heightToWidthRatio] is the inverse, so it has to be flipped here.
 * Clamped to keep a corrupt or zero-sized page from producing a zero-height slot.
 */
private fun wordAspectRatio(page: ReaderPage): Float {
    if (page.width <= 0 || page.height <= 0) return DEFAULT_ASPECT
    return (page.width.toFloat() / page.height).coerceIn(0.1f, 5f)
}

/**
 * Shows or hides the system bars for as long as the caller is composed.
 *
 * # Why this exists
 *
 * The reader's immersive mode used to hide only its own chrome — the page
 * indicator and the title — while claiming in [ReaderUiState.isImmersive] that
 * "the system bars are hidden". They were not: nothing in the app ever touched
 * `WindowInsetsController`, so a tap narrowed the page indicator away and left the
 * clock, the battery and the navigation pill sitting on the artwork.
 *
 * # Why the bars are restored on dispose
 *
 * They are a property of the activity window, not of this screen. Nothing else in
 * the app sets them, so a gallery left in immersive mode would carry the hidden
 * bars into every screen behind it and they would never come back on their own.
 * Restoring in `onDispose` covers every way out — the back gesture, a pop, a tab
 * switch, the activity finishing — because all of them destroy this composition.
 *
 * # Why the behaviour, not just the visibility
 *
 * `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` keeps the gesture affordance: an
 * edge swipe reveals the bars for a moment even while they are hidden. Swiping
 * the status bar down to read a notification has to keep working in a full-screen
 * reader.
 */
@Composable
private fun SystemBarsVisibility(hidden: Boolean) {
    val view = LocalView.current

    DisposableEffect(Unit) {
        onDispose {
            // Always restore, whatever state the screen was left in. See above.
            view.showSystemBars()
        }
    }

    // Keyed on the flag alone, so recomposing for an unrelated reason does not
    // touch the window again — each call here is an IPC to the system UI process.
    LaunchedEffect(hidden) {
        if (hidden) view.hideSystemBars() else view.showSystemBars()
    }
}

private fun View.hideSystemBars() {
    val window = (context as? Activity)?.window ?: return
    WindowCompat.getInsetsController(window, this).apply {
        systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

private fun View.showSystemBars() {
    val window = (context as? Activity)?.window ?: return
    WindowCompat.getInsetsController(window, this).show(WindowInsetsCompat.Type.systemBars())
}

/** Fallback ratio (~A4 portrait) for pages with missing dimensions. */
private const val DEFAULT_ASPECT = 0.707f

/** Vertical gap between consecutive pages. */
private val PAGE_GAP = 2.dp

@Composable
private fun PageIndicator(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC000000))
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
        )
    }
}

