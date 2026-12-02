package com.example.nhentai.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.nhentai.data.preferences.ReaderPreferences
import com.example.nhentai.ui.feature.settings.account.AccountViewModel

/**
 * Provides [ReaderPreferences] to the settings screens.
 *
 * A tiny holder rather than injecting the store directly, because `hiltViewModel`
 * can only construct view models -- and preferences already live long enough on
 * their own, so wrapping them in a second view model with real state would be
 * pointless.
 */
@dagger.hilt.android.lifecycle.HiltViewModel
class SettingsPreferencesHolder @javax.inject.Inject constructor(
    val preferences: ReaderPreferences,
) : androidx.lifecycle.ViewModel()

/**
 * Fetches the captcha site key once and keeps it for the duration of the
 * composable.
 *
 * Shared by the sign-in and registration screens because both need it and the
 * request is identical; only one of them is ever on screen at a time.
 */
@Composable
internal fun rememberCaptchaSiteKey(
    viewModel: AccountViewModel,
): Pair<String?, String?> {
    var siteKey by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.captchaSiteKey().fold(
            onSuccess = { siteKey = it },
            onFailure = { error = it.message },
        )
    }

    return siteKey to error
}
