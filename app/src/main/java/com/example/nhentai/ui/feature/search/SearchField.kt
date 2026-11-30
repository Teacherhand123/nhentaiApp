package com.example.nhentai.ui.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.nhentai.domain.search.SearchToken
import com.example.nhentai.ui.component.FloatingPill
import com.example.nhentai.domain.search.SearchTokenKind
import com.example.nhentai.domain.search.TokenValidity

/**
 * The query input.
 *
 * Built on [BasicTextField] rather than the Material text field because the
 * content has to be an [AnnotatedString]: each token is coloured by what it means,
 * which a plain string field cannot express. Material's field would also add
 * label and container chrome this screen does not want.
 */
@Composable
fun SearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    tokens: List<SearchToken>,
    modifier: Modifier = Modifier,
    onClear: () -> Unit,
) {
    val colours = searchTokenColours()

    // Same pill as the Latest/Popular switch and the page bar, so the three read
    // as one family of controls rather than three different rounded rectangles.
    FloatingPill(modifier = modifier.fillMaxWidth()) {
        Row(
            // Sized to the same 48dp touch target the home screen's switch uses,
            // so the two pills have the same thickness. A thinner row made
            // CircleShape read as a plain rounded rectangle -- at small heights
            // the difference between a capsule and a 20dp corner is invisible.
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                // The decoration box supplies the placeholder, because
                // BasicTextField has no built-in one.
                decorationBox = { inner ->
                    if (value.text.isEmpty()) {
                        Text(
                            "Search — try artist:name or pages:>10",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    inner()
                },
                // Rebuilt from the tokens rather than from the raw string, so the
                // colouring cannot drift out of sync with what the parser saw.
                visualTransformation = SearchHighlightTransformation(
                    tokens = tokens,
                    colours = colours,
                ),
            )
            if (value.text.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(
                        Icons.Filled.Clear,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Colours assigned to each token kind. */
data class SearchTokenColours(
    val keyword: androidx.compose.ui.graphics.Color,
    val phrase: androidx.compose.ui.graphics.Color,
    val filter: androidx.compose.ui.graphics.Color,
    val numeric: androidx.compose.ui.graphics.Color,
    val date: androidx.compose.ui.graphics.Color,
    val negated: androidx.compose.ui.graphics.Color,
    val invalid: androidx.compose.ui.graphics.Color,
)

@Composable
fun searchTokenColours(): SearchTokenColours {
    val scheme = MaterialTheme.colorScheme
    return SearchTokenColours(
        keyword = scheme.onSurface,
        phrase = scheme.primary,
        filter = scheme.tertiary,
        // Numeric and date both come from the server as comparisons, so they
        // share a hue; keeping them distinct from filter tokens is what matters.
        numeric = scheme.secondary,
        date = scheme.secondary,
        negated = scheme.error,
        invalid = scheme.error,
    )
}

/**
 * Colour for one token.
 *
 * Negation wins over the token's own kind: a `-artist:foo` is primarily something
 * being excluded, and colouring it as a normal filter would hide that.
 *
 * Invalid tokens are always red and underlined, which is a stronger signal than
 * colour alone -- it survives colour blindness and greyscale screenshots.
 */
fun colourFor(token: SearchToken, colours: SearchTokenColours): SpanStyle {
    if (token.validity is TokenValidity.Invalid) {
        return SpanStyle(
            color = colours.invalid,
            textDecoration = TextDecoration.Underline,
        )
    }
    val base = when (token.kind) {
        SearchTokenKind.Keyword -> colours.keyword
        SearchTokenKind.Phrase -> colours.phrase
        SearchTokenKind.Filter -> colours.filter
        SearchTokenKind.NumericFilter -> colours.numeric
        SearchTokenKind.DateFilter -> colours.date
    }
    return if (token.negated) {
        SpanStyle(color = colours.negated)
    } else {
        SpanStyle(color = base)
    }
}

/** Human-readable explanation of a syntax problem. */
fun messageFor(error: com.example.nhentai.domain.search.TokenError): String = when (error) {
    com.example.nhentai.domain.search.TokenError.UnclosedQuote ->
        "Missing closing quote"
    com.example.nhentai.domain.search.TokenError.EmptyPhrase ->
        "Empty phrase"
    com.example.nhentai.domain.search.TokenError.MissingValue ->
        "Missing value after the colon"
    com.example.nhentai.domain.search.TokenError.NotANumber ->
        "Expected a number"
    com.example.nhentai.domain.search.TokenError.BadDateUnit ->
        "Date unit must be d, w, m or y"
}

/**
 * Example queries shown while the field is empty.
 *
 * Each one demonstrates a different part of the grammar, so someone who has never
 * read the documentation can discover the language by tapping.
 */
val SearchExamples: List<Pair<String, String>> = listOf(
    "artist:" to "artist:foo",
    "\"phrase\"" to "\"big breasts\"",
    "pages:>10" to "pages:>10",
    "favorites:" to "favorites:>=100",
    "uploaded:" to "uploaded:<7d",
    "exclude" to "-word",
)

/**
 * Example chips.
 *
 * Tapping appends rather than replaces, so a hint is still useful partway through
 * a query.
 */
@Composable
fun SearchExampleChips(
    onExampleClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchExamples.forEach { (label, example) ->
            Surface(
                onClick = { onExampleClick(example) },
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(
                        example,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Builds the coloured text for a query. Extracted so it can be unit-tested. */
fun buildHighlightedQuery(
    text: String,
    tokens: List<SearchToken>,
    colours: SearchTokenColours,
): AnnotatedString = buildAnnotatedString {
    append(text)
    tokens.forEach { token ->
        // Guard against a stale token list outliving an edit: applying a range
        // past the end would throw.
        if (token.range.first < 0 || token.range.last >= text.length) return@forEach
        addStyle(colourFor(token, colours), token.range.first, token.range.last + 1)
    }
}

/** Wraps [buildHighlightedQuery] in the transformation the text field needs. */
private class SearchHighlightTransformation(
    private val tokens: List<SearchToken>,
    private val colours: SearchTokenColours,
) : androidx.compose.ui.text.input.VisualTransformation {

    override fun filter(text: AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val highlighted = buildHighlightedQuery(text.text, tokens, colours)
        return androidx.compose.ui.text.input.TransformedText(highlighted, androidx.compose.ui.text.input.OffsetMapping.Identity)
    }
}

/** Kept for callers that want the base text style. */
internal val SearchFieldTextStyle: TextStyle = TextStyle(fontFamily = FontFamily.Monospace)
