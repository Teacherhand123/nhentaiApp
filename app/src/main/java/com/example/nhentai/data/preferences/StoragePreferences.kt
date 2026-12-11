package com.example.nhentai.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One DataStore instance per process, as the delegate requires. */
private val Context.storageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "storage_preferences",
)

/**
 * The sizes offered by the storage limit control.
 *
 * A fixed ladder rather than a free number: the value only ever needs to be "about
 * this much", and a slider that lands on 3.7 GB helps nobody. Ordered smallest
 * first, with [Unlimited] last.
 */
enum class StorageLimit(val bytes: Long) {
    MB512(512L * 1024 * 1024),
    GB1(1L * 1024 * 1024 * 1024),
    GB2(2L * 1024 * 1024 * 1024),
    GB4(4L * 1024 * 1024 * 1024),
    GB6(6L * 1024 * 1024 * 1024),
    GB10(10L * 1024 * 1024 * 1024),

    /** No cap. The app grows until the device runs out of space. */
    Unlimited(Long.MAX_VALUE),
    ;

    val isUnlimited: Boolean get() = this == Unlimited

    /** Short label for the settings row. */
    val label: String
        get() = when (this) {
            MB512 -> "512 MB"
            GB1 -> "1 GB"
            GB2 -> "2 GB"
            GB4 -> "4 GB"
            GB6 -> "6 GB"
            GB10 -> "10 GB"
            Unlimited -> "Unlimited"
        }

    companion object {
        /** Matches the previous behaviour, where nothing was capped. */
        val Default = GB2

        /** The nearest rung at or below [bytes], for interpreting a stored value. */
        fun fromBytes(bytes: Long): StorageLimit =
            entries.firstOrNull { it.bytes == bytes } ?: Default
    }
}

/**
 * How much space the app is allowed to occupy.
 *
 * # What the limit covers
 *
 * Everything the app writes that is not small and irreplaceable: the image cache,
 * the downloaded galleries, and the WorkManager database. Not the reading-progress
 * file, which is a few kilobytes and would be a perverse thing to delete to save
 * space.
 *
 * # Why a limit exists at all
 *
 * Downloads are the one thing here that grows without bound and is entirely under
 * the user's control, but the image cache is not far behind -- a few hundred
 * megabytes of it is normal. A single number is easier to reason about than "the
 * cache manages itself, the downloads do not".
 */
@Singleton
class StoragePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val dataStore = context.storageDataStore

    val limit: Flow<StorageLimit> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            StorageLimit.fromBytes(prefs[KEY_LIMIT_BYTES] ?: StorageLimit.Default.bytes)
        }

    suspend fun setLimit(limit: StorageLimit) {
        dataStore.edit { it[KEY_LIMIT_BYTES] = limit.bytes }
    }

    /** The current limit, read once. */
    suspend fun currentLimit(): StorageLimit = limit.first()

    val pauseDownloadsOnLowBattery: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            prefs[KEY_PAUSE_DOWNLOADS_ON_LOW_BATTERY] ?: false
        }

    suspend fun setPauseDownloadsOnLowBattery(enabled: Boolean) {
        dataStore.edit { it[KEY_PAUSE_DOWNLOADS_ON_LOW_BATTERY] = enabled }
    }

    /** Whether downloads should pause when battery is low, read once. */
    suspend fun currentPauseDownloadsOnLowBattery(): Boolean =
        pauseDownloadsOnLowBattery.first()

    private companion object {
        val KEY_LIMIT_BYTES = longPreferencesKey("storage_limit_bytes")
        val KEY_PAUSE_DOWNLOADS_ON_LOW_BATTERY =
            booleanPreferencesKey("pause_downloads_on_low_battery")
    }
}
