package com.example.nhentai.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One DataStore per process, as the delegate requires. */
private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "auth_tokens",
)

/** The token pair for the signed-in account. */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
) {
    val isComplete: Boolean get() = accessToken.isNotBlank() && refreshToken.isNotBlank()
}

/**
 * Persists the user's access and refresh tokens.
 *
 * # Storage
 *
 * DataStore, in the app's private directory. On a non-rooted device no other app
 * can read it, but it is *not* encrypted at rest: someone with filesystem access
 * (root, an unlocked bootloader, a full backup) can read the tokens.
 *
 * That is a deliberate, documented trade-off rather than an oversight. Proper
 * protection means wrapping the values with a key from the Android Keystore,
 * which is a meaningful chunk of work. Until then the tokens are treated as
 * sensitive: never logged, never included in error reports, and never written
 * anywhere else.
 *
 * # Why a separate store from the reader preferences
 *
 * Different lifetime and different sensitivity. Clearing reader settings must not
 * sign the user out, and signing out must not reset their reading preferences.
 */
@Singleton
class AuthTokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val dataStore = context.authDataStore

    /** Emits the current pair, or null when signed out. */
    val tokens: Flow<AuthTokens?> = dataStore.data
        // A corrupt file must not crash the app on launch; treat it as signed out
        // and let the next write repair it.
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            val access = prefs[KEY_ACCESS].orEmpty()
            val refresh = prefs[KEY_REFRESH].orEmpty()
            val pair = AuthTokens(access, refresh)
            if (pair.isComplete) pair else null
        }

    /** One-shot read, for callers that already run on a background dispatcher. */
    suspend fun current(): AuthTokens? = tokens.first()

    suspend fun save(tokens: AuthTokens) {
        dataStore.edit { prefs ->
            prefs[KEY_ACCESS] = tokens.accessToken
            prefs[KEY_REFRESH] = tokens.refreshToken
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS)
            prefs.remove(KEY_REFRESH)
        }
    }

    private companion object {
        val KEY_ACCESS = stringPreferencesKey("access_token")
        val KEY_REFRESH = stringPreferencesKey("refresh_token")
    }
}
