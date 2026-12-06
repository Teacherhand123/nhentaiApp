package com.example.nhentai.ui.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.repository.GalleryRepository
import com.example.nhentai.domain.search.SuggestionQuery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tag suggestions for the query box.
 *
 * A view model of its own rather than a corner of [SearchViewModel], because the
 * place suggestions matter most has no search view model at all: Home's search
 * dialog keeps its text local until it is confirmed, and that dialog is the entry
 * point most likely to need help spelling a tag. One implementation shared by the
 * dialog and the search screen keeps the debounce, the cache and the cancel rule in
 * one place.
 *
 * # Typing is not a command
 *
 * The endpoint allows 30 requests a minute, which an ordinary typist would spend in
 * four seconds. Three things keep that from happening, and all three are load-
 * bearing:
 *
 *  - a [DEBOUNCE_MILLIS] pause, cancelled and restarted on every keystroke, so a
 *    word costs one request rather than one per letter;
 *  - a two-character minimum, decided by [SuggestionQuery.resolve] before anything
 *    reaches here, below which the list is unreadable anyway;
 *  - an in-memory cache, so backspacing through a word re-uses an answer instead of
 *    asking for it again.
 *
 * # Silence
 *
 * There is no effects channel here and no error state. A suggestion panel is
 * ambient: it appears when it has something to say and does nothing when it does
 * not. A rate limit or a dropped connection while someone is halfway through
 * spelling an artist is not news, and a banner about it would be the app
 * interrupting a search to talk about itself. The panel simply stays as it is.
 */
@HiltViewModel
class SearchSuggestionsViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SuggestionsUiState())
    val uiState: StateFlow<SuggestionsUiState> = _uiState.asStateFlow()

    /** The debounced request in flight, cancelled whenever the prefix moves. */
    private var job: Job? = null

    /** What the last request was for, so an unchanged prefix is not re-sent. */
    private var lastKey: CacheKey? = null

    /**
     * Answers already paid for, most-recent last.
     *
     * Small on purpose: the useful lifetime of a suggestion list is one word. Bounded
     * so a long session cannot accumulate every prefix ever typed.
     */
    private val cache = object : LinkedHashMap<CacheKey, List<Tag>>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, List<Tag>>) =
            size > CACHE_SIZE
    }

    private data class CacheKey(val type: String?, val query: String)

    /**
     * Called on every edit with what [SuggestionQuery.resolve] produced.
     *
     * A null [prefix] means "this fragment has no suggestions" -- an empty value, a
     * numeric or title field, a one-character prefix -- and clears the panel at once
     * rather than leaving the previous word's list under a new word.
     */
    fun onPrefixChanged(prefix: SuggestionQuery.TagPrefix?) {
        if (prefix == null) {
            job?.cancel()
            lastKey = null
            // The list is cleared, not merely hidden: leaving it up would let a tap
            // insert a tag that has nothing to do with what is now in the box.
            _uiState.value = SuggestionsUiState()
            return
        }

        val key = CacheKey(prefix.type?.apiValue, prefix.query)

        // Same prefix as last time: the debounce is not restarted and no request is
        // spent.
        if (key == lastKey && _uiState.value.items.isNotEmpty()) return

        synchronized(cache) { cache[key] }?.let { cached ->
            job?.cancel()
            lastKey = key
            _uiState.value = SuggestionsUiState(items = cached)
            return
        }

        job?.cancel()
        lastKey = key
        _uiState.update { it.copy(isLoading = true) }
        job = viewModelScope.launch {
            delay(DEBOUNCE_MILLIS)

            val result = galleryRepository.suggestTags(
                query = prefix.query,
                type = prefix.type,
                limit = GalleryRepository.SUGGESTION_LIMIT,
            )

            // A failure empties the panel rather than reporting itself; see the note
            // on the class.
            val items = result.getOrDefault(emptyList())
            if (items.isNotEmpty()) {
                synchronized(cache) { cache[key] = items }
            }
            _uiState.value = SuggestionsUiState(items = items)
        }
    }

    /** Drops the panel, e.g. when the query is submitted. */
    fun clear() {
        job?.cancel()
        lastKey = null
        _uiState.value = SuggestionsUiState()
    }

    private companion object {
        /**
         * Long enough that a word is one request, short enough that the panel does
         * not lag behind the caret. The reader's prefetch debounce was tuned by the
         * same constraint -- a fast sequence of inputs should not start a request per
         * step.
         */
        const val DEBOUNCE_MILLIS = 300L

        /** Enough for a few backspaces, small enough to forget by the next word. */
        const val CACHE_SIZE = 32
    }
}

/**
 * What the panel is showing.
 *
 * [isLoading] is deliberately not rendered as a spinner: the list appears from the
 * previous state or not at all, and a spinner inside a six-row popup would flicker
 * on every keystroke that the debounce already hides.
 */
data class SuggestionsUiState(
    val items: List<Tag> = emptyList(),
    val isLoading: Boolean = false,
)
