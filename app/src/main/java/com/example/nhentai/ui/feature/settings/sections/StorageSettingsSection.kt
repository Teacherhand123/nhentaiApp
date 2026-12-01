package com.example.nhentai.ui.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.data.preferences.StorageLimit
import com.example.nhentai.ui.common.displayLabel
import com.example.nhentai.ui.common.formatBytes
import com.example.nhentai.ui.feature.settings.StorageUiState
import com.example.nhentai.ui.feature.settings.components.SettingsDivider
import com.example.nhentai.ui.feature.settings.components.SettingsRow
import com.example.nhentai.ui.feature.settings.components.SettingsSection

/**
 * Storage: what the app is using and how to get it back.
 *
 * Each row names what it will free. "Clear cache" on its own is the kind of button
 * nobody presses, because nobody knows what it costs -- a size and a count turn it
 * into a decision instead of a gamble.
 */
@Composable
fun StorageSettingsSection(
    state: StorageUiState,
    onLimitChange: (StorageLimit) -> Unit,
    onClearImageCache: () -> Unit,
    onClearReadingProgress: () -> Unit,
    onClearDownloads: () -> Unit,
    onManageDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Deleting every download is the most destructive thing this screen can do, and
    // it is one tap away from a row that sits next to harmless ones. The
    // confirmation names the count and the size so the decision is informed.
    var confirmingDeleteAll by remember { mutableStateOf(false) }

    if (confirmingDeleteAll) {
        DeleteAllDownloadsDialog(
            galleryCount = state.downloadCount,
            bytes = state.downloadsBytes,
            onConfirm = {
                onClearDownloads()
                confirmingDeleteAll = false
            },
            onDismiss = { confirmingDeleteAll = false },
        )
    }

    SettingsSection(title = stringResource(R.string.settings_section_storage), modifier = modifier) {
        // The cap comes first: it is the setting, and everything below is what the
        // setting is about.
        SettingsRow(
            title = stringResource(R.string.storage_limit_title),
            description = when {
                state.limit.isUnlimited ->
                    stringResource(R.string.storage_limit_desc_unlimited)
                state.isOverLimit ->
                    stringResource(
                        R.string.storage_limit_desc_over,
                        formatBytes(state.downloadsBytes + state.imageCacheBytes),
                    )
                else ->
                    stringResource(
                        R.string.storage_limit_desc_using,
                        formatBytes(state.downloadsBytes + state.imageCacheBytes),
                        state.limit.displayLabel(),
                    )
            },
            icon = Icons.Outlined.Storage,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Two rows of chips, wrapping: seven options do not fit on one line and
            // a slider that snaps to fixed steps reads as broken on a phone.
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StorageLimit.entries.forEach { option ->
                    FilterChip(
                        selected = state.limit == option,
                        onClick = { onLimitChange(option) },
                        label = {
                            Text(
                                text = option.displayLabel(),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                    )
                }
            }
        }

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.storage_downloads_title),
            description = if (state.hasDownloads) {
                pluralStringResource(
                    R.plurals.storage_downloads_desc,
                    state.downloadCount,
                    state.downloadCount,
                    formatBytes(state.downloadsBytes),
                )
            } else {
                stringResource(R.string.storage_downloads_empty)
            },
            enabled = state.hasDownloads && !state.isBusy,
            onClick = onManageDownloads,
        )

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.storage_image_cache_title),
            description = if (state.hasImageCache) {
                stringResource(
                    R.string.storage_image_cache_desc,
                    formatBytes(state.imageCacheBytes),
                )
            } else {
                stringResource(R.string.storage_empty)
            },
            icon = Icons.Outlined.Image,
            enabled = !state.isBusy,
            onClick = onClearImageCache,
            trailing = {
                // Wording says what happens, not what the button is called: the
                // list is already full of nouns.
                Text(
                    text = stringResource(R.string.action_clear),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        )

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.storage_progress_title),
            description = if (state.hasProgress) {
                pluralStringResource(
                    R.plurals.storage_progress_desc,
                    state.trackedProgressCount,
                    state.trackedProgressCount,
                )
            } else {
                stringResource(R.string.storage_progress_empty)
            },
            icon = Icons.Outlined.HistoryToggleOff,
            enabled = !state.isBusy,
            onClick = onClearReadingProgress,
            trailing = {
                Text(
                    text = stringResource(R.string.action_clear),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        )

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.storage_delete_all_title),
            description = stringResource(R.string.storage_delete_all_desc),
            icon = Icons.Outlined.DeleteSweep,
            enabled = state.hasDownloads && !state.isBusy,
            onClick = { confirmingDeleteAll = true },
        )
    }
}

/**
 * Confirms before every download is removed.
 *
 * There is no undo: the pages have to be fetched again, gallery by gallery. The
 * count and the size are stated so the tap is made against a number rather than a
 * vague "everything".
 */
@Composable
private fun DeleteAllDownloadsDialog(
    galleryCount: Int,
    bytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val countLabel = pluralStringResource(
        R.plurals.dialog_delete_all_count,
        galleryCount,
        galleryCount,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_delete_all_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    // Two forms rather than an optional trailing clause: the size
                    // is only known once the folders have been walked, and "and
                    // freeing 0 B" is not something to say out loud.
                    text = if (bytes > 0) {
                        stringResource(
                            R.string.dialog_delete_all_body,
                            countLabel,
                            formatBytes(bytes),
                        )
                    } else {
                        stringResource(R.string.dialog_delete_all_body_no_bytes, countLabel)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.dialog_delete_all_body_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.action_delete_all),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
