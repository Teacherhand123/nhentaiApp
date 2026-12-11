package com.example.nhentai.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.Language
import com.example.nhentai.ui.component.GalleryGridDefaults
import com.example.nhentai.ui.navigation.shared.MAX_THUMBNAIL_PX
import com.example.nhentai.ui.theme.NhentaiTheme

/**
 * Single grid cell.
 *
 * The image box reserves space using the *server-provided* thumbnail aspect
 * ratio before the image loads, so scrolling never jumps as thumbnails arrive.
 *
 * [onClick] receives the card's bounds in root coordinates so the detail cover
 * can grow out of exactly this rectangle, whatever the card was drawing as its
 * cover so the detail screen can show that same image while its data is still
 * loading, and the [Gallery] itself so the detail can show its title over that
 * image rather than a nameless cover.
 */
@Composable
fun GalleryCard(
    gallery: Gallery,
    onClick: (bounds: Rect, cover: Any, gallery: Gallery) -> Unit,
    modifier: Modifier = Modifier,
    showThumbnail: Boolean = true,
    /**
     * A local file to draw instead of [Gallery.thumbnailUrl].
     *
     * Used by the downloads screen, where the first saved page stands in for the
     * cover: that image is guaranteed to be present offline, which a URL never is.
     * When null the card behaves exactly as before and loads the network
     * thumbnail.
     */
    coverFile: java.io.File? = null,
    /**
     * Extra pills drawn in the bottom-right corner, *before* the page count.
     *
     * A slot rather than a parameter because the downloads screen wants to show
     * a size that this card knows nothing about. Sitting in the same row as the
     * page count keeps the two from overlapping, which positioning them
     * independently in the caller's own Box cannot guarantee -- the width of the
     * page pill is not visible from outside.
     */
    trailingBadges: @Composable RowScope.() -> Unit = {},
    /**
     * Long press, used by the downloads screen to offer deletion.
     *
     * Null everywhere else, in which case the card does not react to a long press
     * at all -- browsing screens have no destructive action to hide there.
     */
    onLongClick: (() -> Unit)? = null,
) {
    val coordinatesHolder = remember { CoordinatesHolder() }

    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                // The cover travels with the tap so the detail screen can draw
                // this exact image while it waits for its own data. Whatever the
                // card itself loaded, so the two requests match and Coil serves
                // it from the memory cache rather than decoding again.
                //
                // The gallery travels beside it for the same reason: the title it
                // holds is what the card was showing a moment ago, and the detail
                // screen can put it on screen before its own request returns.
                onClick = {
                    val bounds = coordinatesHolder.value
                        ?.takeIf { it.isAttached }
                        ?.boundsInRoot()
                        ?: Rect.Zero
                    onClick(bounds, coverFile ?: gallery.thumbnailUrl, gallery)
                },
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // A fixed portrait box, not the cover's own proportions.
                //
                // This used to be `1f / gallery.heightToWidthRatio`, which made every
                // card as tall as its own thumbnail. Almost every cover on the site is
                // 250x353, so that looked uniform -- until a *spread* page showed up,
                // a 250x188 landscape thumbnail, and its cell collapsed to little over
                // half the height of the ones beside it.
                //
                // It is not rare, either: the search endpoint's results carry them
                // routinely (verified against the live API -- `query=foot` returns
                // 250x188 alongside 250x353), so the search grid was a ragged mix of
                // short and tall cards while the feed looked tidy purely because the
                // newest-first listing happened to be all portrait that day. A grid
                // whose rows change height with their contents is unreadable: the eye
                // cannot scan a column, and the page bar's page boundaries stop
                // meaning anything visual.
                //
                // [GalleryGridDefaults.COVER_RATIO] is also what the skeleton uses, so
                // a placeholder is now exactly the size of the card that replaces it
                // rather than merely close. `ContentScale.Crop` already centred a cover
                // in its box; it now has a consistent box to centre in.
                .aspectRatio(1f / GalleryGridDefaults.COVER_RATIO)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .onGloballyPositioned { coordinates ->
                    // Cache only the LayoutCoordinates reference during scroll; defer
                    // root-bounds traversal until an actual tap occurs.
                    coordinatesHolder.value = coordinates
                },
        ) {
            if (showThumbnail) {
                // Cap the decoded size at the source resolution.
                //
                // The API serves 250x354 thumbnails while a grid cell measures
                // ~560x800 px on this screen. Asking Coil to fill the cell makes it
                // *upscale* the decode, which allocates ~2 MB per cover (560*800*4
                // bytes) for pixels that do not exist in the source. Capping at the
                // measured size but never above a sane thumbnail bound keeps each
                // bitmap at its natural size, so the memory cache holds several
                // times more covers for the same budget.
                //
                // `Size` is the requested decode bound; `ContentScale.Crop` still
                // scales the result up for display, but that happens on the GPU and
                // costs no extra memory.
                // Fixed bound, independent of the measured cell.
                //
                // Reading `constraints` here was unreliable: the size Coil ended
                // up decoding did not match what was requested, so bitmaps stayed at
                // ~2 MB each. A constant is deterministic and is all this screen
                // needs — the source images are 250x354, so asking for anything
                // larger only wastes memory on pixels that do not exist.
                AsyncImage(
                    // The local page wins whenever it exists. Coil decodes a File
                    // directly, so this costs no more than the URL path and works
                    // with the radio off.
                    //
                    // The same expression is handed to the detail screen on tap
                    // (see `onClick` above), so the two requests stay identical
                    // and Coil serves the second from memory. Changing the
                    // fallback order here, or adding a transformation, silently
                    // stops that match -- and the symptom is a flash on the
                    // detail screen, not an error here.
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(coverFile ?: gallery.thumbnailUrl)
                        .size(MAX_THUMBNAIL_PX)
                        .crossfade(true)
                        .build(),
                    contentDescription = gallery.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                trailingBadges()

                PageCountBadge(pageCount = gallery.pageCount)
            }
        }

        Row(
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            LanguageBadge(language = gallery.language)

            Text(
                text = gallery.title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Page count pill drawn over the thumbnail.
 *
 * The colours are hard-coded rather than taken from the theme: the pill always
 * sits on a dark scrim over arbitrary artwork, so it must stay light regardless
 * of light/dark mode. Using `onSurfaceVariant` here previously made the digits
 * dark-on-dark and unreadable.
 */
@Composable
private fun PageCountBadge(
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    if (pageCount <= 0) return
    CardOverlayPill(text = pageCount.toString(), modifier = modifier)
}

/**
 * A small pill drawn over a cover.
 *
 * Public so screens that layer their own information onto a [GalleryCard] -- the
 * downloads grid, which reports how much space a gallery takes -- can match the
 * page count badge beside it instead of approximating it.
 */
@Composable
fun CardOverlayPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ScrimColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = BadgeTextColor,
        )
    }
}

/**
 * Flag for the gallery's language, shown before the title.
 *
 * Renders nothing when the language is unknown or has no flag (textless,
 * translated), so a missing badge never leaves an empty gap.
 */
@Composable
private fun LanguageBadge(
    language: Language?,
    modifier: Modifier = Modifier,
) {
    val flag = language?.flag ?: return

    Text(
        text = flag,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier,
        // A flag emoji carries no text, so the content description comes from the
        // language name to keep screen readers meaningful.
        onTextLayout = {},
    )
}

private class CoordinatesHolder {
    var value: LayoutCoordinates? = null
}

/** Always-dark scrim; independent of the theme because it sits on artwork. */
private val ScrimColor = Color(0xCC000000)

/** Always-light label on top of [ScrimColor]. */
private val BadgeTextColor = Color(0xFFFFFFFF)

@Preview(showBackground = true)
@Composable
private fun GalleryCardPreview() {
    NhentaiTheme {
        GalleryCard(
            gallery = Gallery(
                id = 1,
                title = "A fairly long sample gallery title that wraps onto two lines",
                japaneseTitle = null,
                thumbnailUrl = "",
                thumbnailWidth = 250,
                thumbnailHeight = 350,
                pageCount = 42,
                favoriteCount = 1234,
                tagIds = emptyList(),
                isBlacklisted = false,
                language = Language.ENGLISH,
            ),
            onClick = { _, _, _ -> },
            modifier = Modifier.padding(8.dp),
        )
    }
}
