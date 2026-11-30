package com.example.nhentai.data.preferences

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.nhentai.ui.theme.DefaultAccent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One DataStore instance per process, as the delegate requires. */
private val Context.themeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "theme_preferences",
)

/** How the app chooses light or dark. */
enum class ThemeMode {
    /** Follow the device setting. */
    System,
    Light,
    Dark,
    ;

    val label: String
        get() = when (this) {
            System -> "System"
            Light -> "Light"
            Dark -> "Dark"
        }

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: System
    }
}

/** Everything the theme needs to build a colour scheme. */
data class ThemeSettings(
    /** The colour everything else is derived from. */
    val accent: Color = DefaultAccent,
    val mode: ThemeMode = ThemeMode.System,
    /**
     * True to keep surfaces untinted.
     *
     * Off by default: a slight wash of the accent is what makes a picked colour
     * feel like it belongs to the app rather than being painted on top of it.
     */
    val neutralSurfaces: Boolean = false,
)

/**
 * Stores the user's theme choices.
 *
 * Only the accent and the mode are stored; every other colour is computed from
 * them on each composition. Storing the whole scheme would mean migrating it by
 * hand whenever an algorithm changed, and would let a stale file disagree with what
 * the derivation produces.
 */
@Singleton
class ThemePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val dataStore = context.themeDataStore

    val settings: Flow<ThemeSettings> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            ThemeSettings(
                accent = prefs[KEY_ACCENT]
                    ?.let { Color(it) }
                    ?: DefaultAccent,
                mode = ThemeMode.fromName(prefs[KEY_MODE]),
                neutralSurfaces = prefs[KEY_NEUTRAL_SURFACES] ?: false,
            )
        }

    suspend fun setAccent(color: Color) {
        dataStore.edit { it[KEY_ACCENT] = color.toArgb() }
    }

    suspend fun setMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_MODE] = mode.name }
    }

    suspend fun setNeutralSurfaces(enabled: Boolean) {
        dataStore.edit { it[KEY_NEUTRAL_SURFACES] = enabled }
    }

    private companion object {
        val KEY_ACCENT = intPreferencesKey("accent_argb")
        val KEY_MODE = stringPreferencesKey("theme_mode")
        val KEY_NEUTRAL_SURFACES = androidx.datastore.preferences.core
            .booleanPreferencesKey("neutral_surfaces")
    }
}
