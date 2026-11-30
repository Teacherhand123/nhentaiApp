package com.example.nhentai.ui.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.repository.GallerySortOrder
import com.example.nhentai.ui.component.EmptyState
import com.example.nhentai.ui.feature.home.GalleryCard

/**
 * Search screen: a query box with syntax awareness, a sort selector, and a grid
 * of results.
 *
 * The layout is deliberately the same two-column grid as Home, reusing
 * [GalleryCard], so results look like the rest of the app rather than a separate
 * list style.
 */
@Composable
fun SearchRoute(
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val results = viewModel.results.collectAsLazyPagingItems()

    SearchContent(
        uiState = uiState,
        results = results,
        onQueryChange = viewModel::onQueryChange,
        onSortChange = viewModel::onSortChange,
        onExampleClick = viewModel::applyExample,
        onClear = viewModel::clear,
        onGalleryClick = onGalleryClick,
        onRetry = { results.retry() },
        modifier = modifier,
    )
}

@Composable
private fun SearchContent(
    uiState: SearchUiState,
    results: androidx.paging.compose.LazyPagingItems<Gallery>,
    onQueryChange: (String) -> Unit,
    onSortChange: (GallerySortOrder) -> Unit,
    onExampleClick: (String) -> Unit,
    onClear: () -> Unit,
    onGalleryClick: (galleryId: Long, bounds: Rect) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The field owns its own selection/cursor state, but the text lives in the
    // ViewModel so the parser and the field can never disagree.
    var fieldValue by remember(uiState.query) {
        mutableStateOf(
            TextFieldValue(
                text = uiState.query,
                selection = androidx.compose.ui.text.TextRange(uiState.query.length),
            ),
        )
    }

    val gridState = rememberLazyGridState()

    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        SearchField(
            value = fieldValue,
            onValueChange = { newValue ->
                fieldValue = newValue
                onQueryChange(newValue.text)
            },
            tokens = uiState.parsed.tokens,
            onClear = {
                fieldValue = TextFieldValue("")
                onClear()
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )

        // Syntax problems are stated in words, not just by colour: the underline
        // in the field says "something is wrong here", this says what.
        uiState.parsed.errors.firstOrNull()?.let { error ->
            Text(
                messageFor(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }

        SortRow(
            selected = uiState.sort,
            onSelect = onSortChange,
            modifier = Modifier.padding(horizontal = 12.dp),
        )

        HorizontalDivider(Modifier.padding(top = 4.dp))

        Box(Modifier.weight(1f)) {
            when {
                uiState.isEmptyQuery -> {
                    // Nothing searched yet: teach the syntax instead of showing an
                    // empty grid.
                    Column(
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Search syntax",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "Tap an example to add it to the query.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SearchExampleChips(onExampleClick = onExampleClick)
                    }
                }

                uiState.hasSyntaxError -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Fix the highlighted term to search.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                results.loadState.refresh is LoadState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                results.loadState.refresh is LoadState.Error -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "Search failed",
                            description = "Check your connection and try again.",
                            actionLabel = "Retry",
                            onAction = onRetry,
                        )
                    }
                }

                results.itemCount == 0 -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No results",
                            // Naming the query matters: results lag the text field
                            // by the debounce interval, so without this the message
                            // can look like it refers to something else.
                            description = "Nothing matched \"${uiState.activeQuery}\".",
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            count = results.itemCount,
                            key = { index -> results.peek(index)?.id ?: index },
                        ) { index ->
                            val gallery = results[index]
                            if (gallery != null) {
                                GalleryCard(
                                    gallery = gallery,
                                    onClick = { bounds -> onGalleryClick(gallery.id, bounds) },
                                )
                            }
                        }

                        // Appending more results is reported inline rather than
                        // replacing the grid, so the user keeps their place.
                        if (results.loadState.append is LoadState.Loading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(Modifier.padding(4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sort selector.
 *
 * A row of filter chips rather than a dropdown: there are five options, they fit,
 * and one tap beats two.
 */
@Composable
private fun SortRow(
    selected: GallerySortOrder,
    onSelect: (GallerySortOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        GallerySortOrder.DATE to "Newest",
        GallerySortOrder.POPULAR_TODAY to "Today",
        GallerySortOrder.POPULAR_WEEK to "Week",
        GallerySortOrder.POPULAR_MONTH to "Month",
        GallerySortOrder.POPULAR to "All time",
    )

    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options.size) { index ->
            val (option, label) = options[index]
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label) },
            )
        }
    }
}
