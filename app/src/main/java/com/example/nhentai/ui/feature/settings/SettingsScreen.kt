package com.example.nhentai.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.BuildConfig
import com.example.nhentai.R
import com.example.nhentai.data.preferences.ReaderPreferences
import com.example.nhentai.data.preferences.ReaderSettings
import com.example.nhentai.ui.common.LanguageViewModel
import com.example.nhentai.ui.feature.settings.account.AccountEffect
import com.example.nhentai.ui.feature.settings.account.AccountViewModel
import com.example.nhentai.ui.feature.settings.account.accountMessageTexts
import com.example.nhentai.ui.feature.settings.components.SettingsSection
import com.example.nhentai.ui.feature.settings.sections.AccountSettingsSection
import com.example.nhentai.ui.feature.settings.sections.PersonalizationSettingsSection
import com.example.nhentai.ui.feature.settings.sections.StorageSettingsSection
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.rememberChromeVisibility
import com.example.nhentai.ui.theme.ThemeViewModel
import kotlinx.coroutines.launch

/**
 * Settings, as a vertical list of themed groups.
 *
 * Account, personalization and storage, in that order: the account is what most
 * people open this screen for, and storage is what they come back to. Groups are
 * separated visually rather than merged into one long list, because an item's
 * meaning depends on the group it belongs to -- "Clear" under Downloads and
 * "Clear" under the cache do very different things.
 *
 * Sub-screens remain separate navigation destinations, not branches of a `when`
 * here, so the system back gesture walks them one level at a time.
 */
@Composable
fun SettingsRoute(
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    onManageDownloads: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: AccountViewModel = hiltViewModel(),
    storageViewModel: StorageViewModel = hiltViewModel(),
    readerPreferences: ReaderPreferences = hiltViewModel<SettingsPreferencesHolder>().preferences,
    themeViewModel: ThemeViewModel = hiltViewModel(),
    languageViewModel: LanguageViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val storageState by storageViewModel.uiState.collectAsStateWithLifecycle()
    val readerSettings by readerPreferences.settings
        .collectAsStateWithLifecycle(initialValue = ReaderSettings())

    // The same instance MainActivity renders from: both resolve against the
    // activity's ViewModelStore, so changing the accent here redraws the whole app
    // rather than only this screen.
    val themeSettings by themeViewModel.settings.collectAsStateWithLifecycle()

    // And the same is true of the language: writing through this instance is what
    // makes the root recompose with a new `LocalConfiguration`.
    val language by languageViewModel.language.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    // Scroll drives the bottom bar, exactly as on Home and Favourites. A settings
    // page is long enough that the same rule applies: reading down should get the
    // navigation out of the way.
    LaunchedEffect(scrollState) {
        chrome.attachScope(this)

        var lastOffset = scrollState.value
        snapshotFlow { scrollState.value }.collect { offset ->
            val delta = (offset - lastOffset).toFloat()
            lastOffset = offset
            chrome.onScroll(delta)
        }
    }

    val accountMessages = accountMessageTexts()
    LaunchedEffect(viewModel, accountMessages) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AccountEffect.Message ->
                    snackbarHostState.showSnackbar(accountMessages.getValue(effect.message))
            }
        }
    }

    // The message is resolved here, not in the view model: the snackbar is shown
    // in whatever language is selected at the moment it appears, which a finished
    // string baked in the view model could not promise.
    val storageMessages = storageMessageTexts()
    LaunchedEffect(storageViewModel, storageMessages) {
        storageViewModel.effects.collect { effect ->
            when (effect) {
                is StorageEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(storageMessages.getValue(effect.message))
            }
        }
    }

    // Sizes are re-measured on every return rather than held from first composition:
    // the user may have been downloading, reading, or clearing something in another
    // tab, and a storage screen showing yesterday's numbers is worse than no numbers.
    LifecycleResumeEffect(storageViewModel) {
        storageViewModel.measure()
        onPauseOrDispose { }
    }

    Scaffold(
        modifier = modifier,
        // No automatic insets; the app's own Scaffold already reserves the bottom
        // bar, and applying them twice made the content sit too low.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .verticalScroll(scrollState)
                .padding(top = statusBarInset(), bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AccountSettingsSection(
                state = uiState,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
                onSessionsClick = onSessionsClick,
                onApiKeysClick = onApiKeysClick,
                // Signing out stays on this screen, so the confirmation has to be
                // shown here rather than by whoever navigated in.
                onSignOut = { viewModel.signOut() },
            )

            PersonalizationSettingsSection(
                settings = readerSettings,
                theme = themeSettings,
                language = language,
                onAccentChange = themeViewModel::setAccent,
                onThemeModeChange = themeViewModel::setMode,
                onNeutralSurfacesChange = themeViewModel::setNeutralSurfaces,
                onLanguageChange = languageViewModel::setLanguage,
                onPrefetchOnWifiOnlyChange = { enabled ->
                    scope.launch { readerPreferences.setPrefetchOnWifiOnly(enabled) }
                },
                onPrefetchPageCountChange = { count ->
                    scope.launch { readerPreferences.setPrefetchPageCount(count) }
                },
            )

            StorageSettingsSection(
                state = storageState,
                onLimitChange = storageViewModel::setLimit,
                onClearImageCache = storageViewModel::clearImageCache,
                onClearReadingProgress = storageViewModel::clearReadingProgress,
                onClearDownloads = storageViewModel::clearDownloads,
                onManageDownloads = onManageDownloads,
            )

            SettingsSection(title = stringResource(R.string.settings_section_about)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Status-bar height in dp, applied as padding rather than an inset modifier. */
@Composable
private fun statusBarInset() = with(LocalDensity.current) {
    WindowInsets.statusBars.getTop(this).toDp()
}

/**
 * Provides [ReaderPreferences] to this screen.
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

/**
 * Turns each [StorageMessage] into the text for its snackbar.
 *
 * Built once per composition as a whole map rather than resolved per event: the
 * `stringResource` calls have to happen during composition, and an effect that
 * fired while the screen was rebuilt in another language would otherwise have a
 * mix of the two.
 */
@Composable
private fun storageMessageTexts(): Map<StorageMessage, String> = mapOf(
    StorageMessage.CacheCleared to stringResource(R.string.storage_msg_cache_cleared),
    StorageMessage.ProgressCleared to stringResource(R.string.storage_msg_progress_cleared),
    StorageMessage.DownloadsDeleted to stringResource(R.string.storage_msg_downloads_deleted),
    StorageMessage.DeleteDownloadsFailed to stringResource(R.string.storage_err_delete_downloads),
)
