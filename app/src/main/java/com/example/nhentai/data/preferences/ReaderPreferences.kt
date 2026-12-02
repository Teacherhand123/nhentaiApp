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
     * Only warm the disk cache while on Wi-Fi.
     *
     * Prefetching on mobile data trades the user's traffic for a smoother scroll,
     * which is not a call to make on their behalf. Default on.
     */
    val prefetchOnWifiOnly: Boolean = true,
    /**
     * How many pages ahead to warm.
     *
     * `0` disables prefetching entirely rather than meaning "warm the page you
     * are on" -- `PagePrefetcher` returns early on anything `<= 0`, and the
     * settings screen renders that value as an explicit "off" rather than as a
     * count of zero pages.
     */
    val prefetchPageCount: Int = 1,
)

/**
 * Reads and writes reader settings.
 *
 * Backed by DataStore rather than `SharedPreferences` because the values are read
 * from a composable and must be observable: flipping the Wi-Fi-only switch has to
 * take effect without a restart.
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
                prefetchOnWifiOnly = prefs[KEY_WIFI_ONLY] ?: true,
                prefetchPageCount = prefs[KEY_PREFETCH_COUNT] ?: 1,
            )
        }

    suspend fun setPrefetchOnWifiOnly(enabled: Boolean) {
        dataStore.edit { it[KEY_WIFI_ONLY] = enabled }
    }

    suspend fun setPrefetchPageCount(count: Int) {
        dataStore.edit { it[KEY_PREFETCH_COUNT] = count.coerceIn(MIN_PREFETCH, MAX_PREFETCH) }
    }

    private companion object {
        val KEY_WIFI_ONLY = booleanPreferencesKey("prefetch_wifi_only")
        val KEY_PREFETCH_COUNT = intPreferencesKey("prefetch_page_count")

        const val MIN_PREFETCH = 0
        const val MAX_PREFETCH = 3
    }
}
