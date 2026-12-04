package com.example.nhentai.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One DataStore instance per process, as the delegate requires. */
private val Context.readerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reader_preferences",
)

/** Settings that affect the reader. */
data class ReaderSettings(
    /**
     * How many pages ahead to warm.
     *
     * `0` disables prefetching entirely rather than meaning "warm the page you
     * are on" -- `PagePrefetcher` returns early on anything `<= 0`, and the
     * settings screen renders that value as an explicit "off" rather than as a
     * count of zero pages.
     *
     * Applies on whatever connection is in use. There used to be a separate
     * "Wi-Fi only" switch, but with it on, the count said nothing about what
     * actually happened on mobile data: the chips read 3 while the reader
     * prefetched nothing. One control that always describes the outcome beats
     * two that can contradict each other, and a reader who wants to spend no
     * traffic on prefetching picks `0`.
     */
    val prefetchPageCount: Int = 1,
    /**
     * Darkens the artwork in the reader.
     *
     * A 45% black scrim over the whole page area, for reading in the dark: a
     * white page at full brightness in a black room is painful, and the system
     * brightness slider is already at its floor for most people who want this. A
     * mask is the only control that goes below it.
     *
     * A switch rather than a slider on purpose. The useful range is narrow and
     * the whole setting exists for one situation, so a single step is the whole
     * choice; a slider would be a control to fiddle with in the dark rather than
     * a fix. The amount itself lives in the reader, as `DIM_ALPHA`.
     */
    val dimEnabled: Boolean = false,
)

/**
 * Reads and writes reader settings.
 *
 * Backed by DataStore rather than `SharedPreferences` because the values are read
 * from a composable and must be observable: changing the page count has to take
 * effect without a restart.
 */
@Singleton
class ReaderPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val dataStore = context.readerDataStore

    val settings: Flow<ReaderSettings> = dataStore.data
        // A corrupt or unreadable file must not crash the reader; fall back to
        // defaults and let the next write repair it.
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            ReaderSettings(
                prefetchPageCount = prefs[KEY_PREFETCH_COUNT] ?: 1,
                dimEnabled = prefs[KEY_DIM_ENABLED] ?: false,
            )
        }

    suspend fun setPrefetchPageCount(count: Int) {
        dataStore.edit { it[KEY_PREFETCH_COUNT] = count.coerceIn(MIN_PREFETCH, MAX_PREFETCH) }
    }

    suspend fun setDimEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_DIM_ENABLED] = enabled }
    }

    private companion object {
        val KEY_PREFETCH_COUNT = intPreferencesKey("prefetch_page_count")
        val KEY_DIM_ENABLED = booleanPreferencesKey("dim_enabled")

        const val MIN_PREFETCH = 0
        const val MAX_PREFETCH = 3
    }
}
