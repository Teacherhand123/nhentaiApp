package com.example.nhentai.ui.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brightness4
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.data.preferences.AppLanguage
import com.example.nhentai.data.preferences.ReaderSettings
import com.example.nhentai.data.preferences.ThemeMode
import com.example.nhentai.data.preferences.ThemeSettings
import com.example.nhentai.ui.common.displayLabel
import com.example.nhentai.ui.feature.settings.components.SettingsDivider
import com.example.nhentai.ui.feature.settings.components.SettingsRow
import com.example.nhentai.ui.feature.settings.components.SettingsSection

/**
 * Preferences that change how the app looks and behaves.
 *
 * Everything here applies immediately -- there is no save button anywhere in
 * Settings, and a switch that silently waited to be confirmed would be the one
 * thing users would not think to check.
 */
@Composable
fun PersonalizationSettingsSection(
    settings: ReaderSettings,
    theme: ThemeSettings,
    language: AppLanguage,
    onAccentChange: (Color) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onNeutralSurfacesChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onPrefetchPageCountChange: (Int) -> Unit,
    onDimEnabledChange: (Boolean) -> Unit,
    onShowSearchFilterChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // No title: the screen's own heading already says "Personalization".
    SettingsSection(title = null, modifier = modifier) {
        // Language first: it is the one setting that changes how every *other*
        // row on this screen reads, so it belongs at the top rather than buried
        // under the colours.
        SettingsRow(
            title = stringResource(R.string.settings_language_title),
            description = stringResource(R.string.settings_language_desc),
            icon = Icons.Outlined.Translate,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppLanguage.entries.forEach { option ->
                FilterChip(
                    selected = language == option,
                    onClick = { onLanguageChange(option) },
                    label = {
                        // Each option names itself in its own language; see
                        // `AppLanguage.displayLabel`.
                        Text(option.displayLabel(), style = MaterialTheme.typography.labelLarge)
                    },
                )
            }
        }

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.settings_accent_title),
            description = stringResource(R.string.settings_accent_desc),
            icon = Icons.Outlined.Palette,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PresetAccents.forEach { color ->
                ColorSwatch(
                    color = color,
                    selected = color.toArgb() == theme.accent.toArgb(),
                    onClick = { onAccentChange(color) },
                )
            }
        }

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.settings_appearance_title),
            description = stringResource(R.string.settings_appearance_desc),
            icon = Icons.Outlined.Brightness4,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = theme.mode == mode,
                    onClick = { onThemeModeChange(mode) },
                    label = {
                        Text(mode.displayLabel(), style = MaterialTheme.typography.labelLarge)
                    },
                )
            }
        }

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.settings_neutral_title),
            description = stringResource(R.string.settings_neutral_desc),
            trailing = {
                Switch(
                    checked = theme.neutralSurfaces,
                    onCheckedChange = onNeutralSurfacesChange,
                )
            },
        )

        SettingsDivider()

        // Sits directly under Appearance: it is the same kind of control -- how
        // the screen looks -- but scoped to the reader rather than the whole app.
        //
        // A switch rather than a slider: the setting exists for one situation --
        // reading in the dark -- and has one useful amount. See
        // [ReaderSettings.dimEnabled].
        SettingsRow(
            title = stringResource(R.string.settings_dim_title),
            description = stringResource(R.string.settings_dim_desc),
            icon = Icons.Outlined.DarkMode,
            trailing = {
                Switch(
                    checked = settings.dimEnabled,
                    onCheckedChange = onDimEnabledChange,
                )
            },
        )

        SettingsDivider()

        // A row of chips rather than a drop-down: there are four options and the
        // whole point is to see which one is active without opening anything.
        // "Off" is in this row rather than a separate switch, so the count shown
        // is the count that will be used -- on any connection.
        SettingsRow(
            title = stringResource(R.string.settings_prefetch_count_title),
            description = if (settings.prefetchPageCount == 0) {
                stringResource(R.string.settings_prefetch_count_off_desc)
            } else {
                stringResource(R.string.settings_prefetch_count_desc)
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PREFETCH_OPTIONS.forEach { count ->
                FilterChip(
                    selected = settings.prefetchPageCount == count,
                    onClick = { onPrefetchPageCountChange(count) },
                    label = {
                        Text(
                            text = if (count == 0) {
                                stringResource(R.string.settings_prefetch_off)
                            } else {
                                count.toString()
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
            }
        }

        SettingsDivider()

        // Last in the section, because it is the only row about a screen other
        // than the reader.
        //
        // A switch rather than a chip row: there are two states and no useful
        // middle ground, and "off" is the absence of a button rather than a
        // different count of one.
        //
        // On by default. The search box already accepts `language:`, `pages:`
        // and `uploaded:` as syntax, so someone who writes queries by hand may
        // not want a popup setting the same fields -- but a user who does not
        // know the grammar has no way to filter at all without it.
        SettingsRow(
            title = stringResource(R.string.settings_search_filter_title),
            description = stringResource(R.string.settings_search_filter_desc),
            icon = Icons.Outlined.FilterAlt,
            trailing = {
                Switch(
                    checked = settings.showSearchFilter,
                    onCheckedChange = onShowSearchFilterChange,
                )
            },
        )
    }
}

/** Page counts offered by the prefetch chips. Zero disables prefetching. */
private val PREFETCH_OPTIONS = listOf(0, 1, 2, 3)
