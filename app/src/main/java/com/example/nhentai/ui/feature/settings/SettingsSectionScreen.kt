package com.example.nhentai.ui.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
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
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerTone
import com.example.nhentai.ui.component.LocalBannerQueue
import com.example.nhentai.ui.feature.settings.account.AccountEffect
import com.example.nhentai.ui.feature.settings.account.AccountMessage
import com.example.nhentai.ui.feature.settings.account.AccountViewModel
import com.example.nhentai.ui.feature.settings.account.accountMessageTexts
import com.example.nhentai.ui.feature.settings.components.SettingsDetailScaffold
import com.example.nhentai.ui.feature.settings.components.SettingsSection
import com.example.nhentai.ui.feature.settings.sections.AboutSettingsSection
import com.example.nhentai.ui.feature.settings.sections.AccountSettingsSection
import com.example.nhentai.ui.feature.settings.sections.PersonalizationSettingsSection
import com.example.nhentai.ui.feature.settings.sections.StorageSettingsSection
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.SettingsSectionKey
import com.example.nhentai.ui.navigation.rememberChromeVisibility
import com.example.nhentai.ui.theme.ThemeViewModel
import kotlinx.coroutines.launch

/**
 * One section of Settings, pushed from the landing list.
 *
 * A single composable switched on [section] rather than four screens: they share the
 * whole frame -- title, scroll behaviour, the corner button, the snackbar that
 * reports what a clear just did -- and only the body differs. Four near-identical
 * files would be four places to fix the next bug in that frame.
 *
 * The effect plumbing lives here for the same reason. Account and storage both
 * report outcomes through snackbars, and a snackbar host has to be above whatever
 * emits it, so it belongs to the frame rather than to each section's body.
 */
@Composable
fun SettingsSectionRoute(
    section: SettingsSectionKey,
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    viewModel: AccountViewModel = hiltViewModel(),
    storageViewModel: StorageViewModel = hiltViewModel(),
    readerPreferences: ReaderPreferences = hiltViewModel<SettingsPreferencesHolder>().preferences,
    updateViewModel: UpdateViewModel = hiltViewModel(),
    themeViewModel: ThemeViewModel = hiltViewModel(),
    languageViewModel: LanguageViewModel = hiltViewModel(),
) {
    val accountState by viewModel.uiState.collectAsStateWithLifecycle()
    val storageState by storageViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
    val readerSettings by readerPreferences.settings
        .collectAsStateWithLifecycle(initialValue = ReaderSettings())

    // The same instances MainActivity renders from: both resolve against the
    // activity's ViewModelStore, so changing the accent here redraws the whole app
    // rather than only this screen.
    val themeSettings by themeViewModel.settings.collectAsStateWithLifecycle()
    val language by languageViewModel.language.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()

    // The app-wide queue, not one owned by this frame. Account and storage both
    // report through it, and so does everything else -- which is what lets a
    // sign-out confirmation look like a download notice.
    val banners = LocalBannerQueue.current

    val accountMessages = accountMessageTexts()
    LaunchedEffect(viewModel, accountMessages, banners) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AccountEffect.Message -> banners.show(
                    BannerMessage(
                        text = accountMessages.getValue(effect.message),
                        // Signing in and creating an account succeeded; signing
                        // out is not a success, just something the user asked
                        // for, so it keeps the neutral tone.
                        tone = when (effect.message) {
                            AccountMessage.SignedIn,
                            AccountMessage.Created,
                            -> BannerTone.Success

                            AccountMessage.SignedOut,
                            AccountMessage.SignedOutEverywhere,
                            AccountMessage.DeviceSignedOut,
                            AccountMessage.KeyRevoked,
                            -> BannerTone.Info
                        },
                    ),
                )
            }
        }
    }

    val storageMessages = storageMessageTexts()
    LaunchedEffect(storageViewModel, storageMessages, banners) {
        storageViewModel.effects.collect { effect ->
            when (effect) {
                is StorageEffect.ShowMessage -> banners.show(
                    BannerMessage(
                        text = storageMessages.getValue(effect.message),
                        // Freeing space worked; failing to free it did not.
                        tone = when (effect.message) {
                            StorageMessage.DeleteDownloadsFailed -> BannerTone.Error
                            else -> BannerTone.Success
                        },
                    ),
                )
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

    SettingsDetailScaffold(
        title = stringResource(section.labelResId),
        modifier = modifier,
        chrome = chrome,
    ) {
        when (section) {
            SettingsSectionKey.ACCOUNT -> AccountSettingsSection(
                state = accountState,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
                onSessionsClick = onSessionsClick,
                onApiKeysClick = onApiKeysClick,
                // Signing out stays on this screen, so the confirmation has to be
                // shown here rather than by whoever navigated in.
                onSignOut = { viewModel.signOut() },
            )

            SettingsSectionKey.PERSONALIZATION -> PersonalizationSettingsSection(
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

            SettingsSectionKey.STORAGE -> StorageSettingsSection(
                state = storageState,
                onLimitChange = storageViewModel::setLimit,
                onClearImageCache = storageViewModel::clearImageCache,
                onClearReadingProgress = storageViewModel::clearReadingProgress,
                onClearDownloads = storageViewModel::clearDownloads,
            )

            // No title: the screen's own heading already says "About".
            SettingsSectionKey.ABOUT -> AboutSettingsSection(
                state = updateState,
                versionText = stringResource(
                    R.string.settings_version,
                    updateViewModel.currentVersion,
                ),
                onCheckForUpdate = updateViewModel::checkForUpdate,
                onDownloadAndInstall = updateViewModel::downloadAndInstall,
                onCancelDownload = updateViewModel::cancelDownload,
                onOpenInstallPermission = updateViewModel::openInstallPermissionSettings,
            )
        }
    }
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
