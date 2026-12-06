package com.example.nhentai.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.domain.search.SearchToken
import com.example.nhentai.domain.search.TokenValidity

/**
 * A query's terms as removable capsules.
 *
 * Two screens show this row and for the same reason: once a query has been submitted
 * it lives behind a round button's dialog, one tap away, and the results on screen
 * belong to something the user can no longer see. The row is what makes the search
 * legible -- which terms are in force, and a way to drop one without reopening the
 * dialog and editing a string by hand.
 *
 * It therefore lives in `ui/component` rather than beside either caller. It was
 * written for the search screen and stays exactly the same on favourites, which is
 * the only way the two can be trusted to agree about what a term looks like or what
 * tapping its X does.
 *
 * # Alongside the buttons, not under them
 *
 * It shares a row with the round buttons rather than taking a band of its own. That
 * is the row's whole justification: it costs no vertical space, so a screen that is
 * already mostly header does not grow a second one for information that only has to
 * be glanced at.
 *
 * The capsules are built to the buttons' measurements -- [CircleShape] for the ends,
 * [RoundActionDefaults.ButtonSize] for the height, and a text size that reads at that
 * height rather than a chip's `labelMedium`. A capsule 26dp tall beside a 48dp circle
 * would look like a badge that fell off something.
 *
 * # Why it scrolls
 *
 * A query can carry more terms than a phone width holds, and the alternative to
 * scrolling is wrapping -- which would make the header grow downward as terms were
 * kept, pushing the results down mid-session. A single row that scrolls keeps the
 * header one row tall however long the query is.
 *
 * @param tokens Terms to draw. An empty list draws nothing at all, which is how a
 *   caller hides the row: there is no state in which an empty row is worth showing.
 */
@Composable
fun QueryTermsRow(
    tokens: List<SearchToken>,
    onRemove: (SearchToken) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tokens.isEmpty()) return

    LazyRow(
        // Height comes from the capsules, which are given one explicitly below.
        //
        // `fillMaxHeight()` here was the bug: the constraint this row receives is
        // whatever the parent column has left, which is most of the screen. The row
        // took all of it and the capsules -- also filling their height -- became
        // full-screen peach-coloured blocks. A lazy row has no opinion about its own
        // height, so it has to be told one, and telling it `fillMaxHeight` is telling
        // it "as tall as the screen allows".
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Keyed on index rather than text: two identical terms are legal in a query
        // (`foot foot`), and a key has to be unique within the list.
        items(count = tokens.size, key = { index -> index }) { index ->
            val token = tokens[index]
            TermCapsule(token = token, onRemove = { onRemove(token) })
        }
    }
}

/**
 * One term, with its remove affordance.
 *
 * The X sits inside the capsule on its right, which is where a removable chip puts it
 * everywhere else: the thing being removed and the control that removes it are one
 * object, and separating them would leave a row of text with a row of small targets
 * beside it.
 */
@Composable
private fun TermCapsule(
    token: SearchToken,
    onRemove: () -> Unit,
) {
    // Invalid terms are drawn in the error colour. The parser refuses to send a query
    // it cannot read, so an invalid term here means the query was edited into that
    // state after it ran -- which is worth marking in the row that describes the
    // search, rather than letting the row look healthy.
    val isInvalid = token.validity is TokenValidity.Invalid

    // Resolved here rather than inside `semantics { }`: that block is not a
    // composable scope, so a `stringResource` cannot be called from within it.
    val removeLabel = stringResource(R.string.search_cd_remove_term, token.text)

    Surface(
        onClick = onRemove,
        shape = CircleShape,
        color = if (isInvalid) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = RoundActionDefaults.SurfaceAlpha)
        },
        // Matching the round buttons beside it: the same translucent surface over the
        // artwork, and the same elevation so the row reads as one set of controls.
        tonalElevation = RoundActionDefaults.TonalElevation,
        shadowElevation = RoundActionDefaults.ShadowElevation,
        // The same diameter as the round buttons in this row -- that is the whole
        // point of putting the capsules here rather than on a line of their own.
        //
        // A fixed height, not `fillMaxHeight()`: the surface has no content of a
        // predictable size, so filling means "as tall as whatever is above me", and
        // above it is the header column's leftover space.
        modifier = Modifier
            .height(RoundActionDefaults.ButtonSize)
            .semantics {
                // A resource, not the term glued to an English word: this row is
                // drawn on a screen that switches language, and "— remove" would
                // have stayed English in a Chinese interface.
                contentDescription = removeLabel
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                // As written, including a leading minus and any quotes: this row
                // reports the query rather than prettifying it.
                text = token.text,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isInvalid) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Icon(
                imageVector = Icons.Filled.Close,
                // Null: the row's own description already names what the tap does,
                // and a second announcement per capsule would make a six-term query
                // read as twelve things.
                contentDescription = null,
                tint = if (isInvalid) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(CAPSULE_ICON_SIZE),
            )
        }
    }
}

/**
 * The X, at 18dp.
 *
 * Sized for the capsule's `bodyMedium` text rather than a chip's `labelMedium`: at
 * 16dp it read as a speck beside 14sp monospace. The capsule itself is the touch
 * target -- 48dp tall, and the whole of it is the remove action.
 */
private val CAPSULE_ICON_SIZE = 18.dp
