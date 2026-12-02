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
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.R
import com.example.nhentai.ui.common.displayLabel
import com.example.nhentai.ui.feature.settings.components.SettingsDivider
import com.example.nhentai.ui.feature.settings.components.SettingsRow
import com.example.nhentai.ui.feature.settings.components.SettingsSection
import com.example.nhentai.ui.navigation.ChromeVisibility
import com.example.nhentai.ui.navigation.SettingsSectionKey
import com.example.nhentai.ui.navigation.rememberChromeVisibility

/**
 * Settings, as a list of sections.
 *
 * This screen shows no settings at all -- only the sections that hold them. Each one
 * is a row that pushes its own screen, which keeps the top level short enough to
 * read at a glance; the alternative was one long scroll where the thing being looked
 * for was always somewhere off the bottom.
 *
 * The rows carry a summary of what is behind them where one is cheap and useful --
 * how much is stored, whether the account is signed in -- so a glance down the list
 * answers "is there anything I need to deal with?" without opening all four.
 */
@Composable
fun SettingsRoute(
    onSectionClick: (SettingsSectionKey) -> Unit,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility = rememberChromeVisibility(),
    storageViewModel: StorageViewModel = hiltViewModel(),
) {
    // Only storage's state is read: it carries the chosen limit, which is the one
    // value the landing list reports. The account section's summary names what the
    // section contains, not who is signed in.
    val storageState by storageViewModel.uiState.collectAsStateWithLifecycle()

    // Re-read the cap on every return.
    //
    // The cap is the one thing here that can be changed elsewhere -- under Storage,
    // one screen away -- and this view model holds a separate instance from that
    // screen's. Without this, coming back after raising the limit would show the old
    // number in the row that exists to show the new one.
    LifecycleResumeEffect(storageViewModel) {
        storageViewModel.refreshLimit()
        onPauseOrDispose { }
    }

    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Scroll drives the bottom bar, exactly as on Home and Favourites.
    LaunchedEffect(scrollState) {
        chrome.attachScope(this)

        var lastOffset = scrollState.value
        snapshotFlow { scrollState.value }.collect { offset ->
            chrome.onScroll((offset - lastOffset).toFloat())
            lastOffset = offset
        }
    }

    val statusBarInset = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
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
                // A little air under the status bar, since there is no heading to
                // provide it: without it the first card starts flush against the
                // clock and looks clipped rather than placed.
                .padding(top = statusBarInset + 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // No heading. The bottom bar already says "Settings" and is highlighted
            // while this screen is shown, so a title here repeated the one thing on
            // the screen the user could not have been in any doubt about -- at the
            // cost of pushing the first row down.
            SettingsSection(title = null) {
                SettingsSectionKey.entries.forEachIndexed { index, section ->
                    if (index > 0) SettingsDivider()

                    SettingsRow(
                        title = stringResource(section.labelResId),
                        icon = section.icon,
                        description = settingsSectionSummary(section, storageState),
                        onClick = { onSectionClick(section) },
                    )
                }
            }
        }
    }
}

/**
 * One line saying what is behind each section.
 *
 * A door with no label on it is a guess. Each row names the kinds of things the
 * section changes rather than reporting current values: a landing list is for
 * deciding where to go, and a value that changes while you are not looking is a
 * worse hint than "accent colour, theme, language".
 */
@Composable
private fun settingsSectionSummary(
    section: SettingsSectionKey,
    storage: StorageUiState,
): String = when (section) {
    SettingsSectionKey.ACCOUNT -> stringResource(R.string.settings_summary_account)

    SettingsSectionKey.PERSONALIZATION ->
        stringResource(R.string.settings_summary_personalization)

    // The one row that also reports a setting. The cap is what a user opens this
    // section to check, so it is named alongside what else is there -- the row has
    // room for both, and dropping either would make it the only section whose
    // description does not say what it contains.
    SettingsSectionKey.STORAGE -> stringResource(
        R.string.settings_summary_storage,
        storage.limit.displayLabel(),
    )

    SettingsSectionKey.ABOUT -> stringResource(R.string.settings_summary_about)
}
