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
import androidx.compose.ui.unit.dp
import com.example.nhentai.data.preferences.StorageLimit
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

    SettingsSection(title = "Storage", modifier = modifier) {
        // The cap comes first: it is the setting, and everything below is what the
        // setting is about.
        SettingsRow(
            title = "Storage limit",
            description = when {
                state.limit.isUnlimited ->
                    "No cap. The app grows until the device runs out of space."
                state.isOverLimit ->
                    "Currently using ${formatBytes(state.downloadsBytes + state.imageCacheBytes)}, " +
                        "over this limit. New downloads will be refused."
                else ->
                    "Using ${formatBytes(state.downloadsBytes + state.imageCacheBytes)} " +
                        "of ${state.limit.label}."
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
                                text = option.label,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                    )
                }
            }
        }

        SettingsDivider()

        SettingsRow(
            title = "Downloads",
            description = if (state.hasDownloads) {
                "${state.downloadCount} ${if (state.downloadCount == 1) "gallery" else "galleries"} · " +
                    formatBytes(state.downloadsBytes)
            } else {
                "Nothing saved for offline reading."
            },
            enabled = state.hasDownloads && !state.isBusy,
            onClick = onManageDownloads,
        )

        SettingsDivider()

        SettingsRow(
            title = "Image cache",
            description = if (state.hasImageCache) {
                "${formatBytes(state.imageCacheBytes)} of covers and pages"
            } else {
                "Empty."
            },
            icon = Icons.Outlined.Image,
            enabled = !state.isBusy,
            onClick = onClearImageCache,
            trailing = {
                // Wording says what happens, not what the button is called: the
                // list is already full of nouns.
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        )

        SettingsDivider()

        SettingsRow(
            title = "Reading progress",
            description = if (state.hasProgress) {
                "Remembers the last page of ${state.trackedProgressCount} " +
                    if (state.trackedProgressCount == 1) "gallery." else "galleries."
            } else {
                "No gallery has a remembered page."
            },
            icon = Icons.Outlined.HistoryToggleOff,
            enabled = !state.isBusy,
            onClick = onClearReadingProgress,
            trailing = {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        )

        SettingsDivider()

        SettingsRow(
            title = "Delete all downloads",
            description = "Removes every saved gallery. Reading progress goes with them.",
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete all downloads?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    buildString {
                        append("This removes ")
                        append(galleryCount)
                        append(if (galleryCount == 1) " gallery" else " galleries")
                        if (bytes > 0) {
                            append(", freeing ${formatBytes(bytes)}")
                        }
                        append('.')
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "They will have to be downloaded again to read offline, and any " +
                        "remembered reading positions are cleared too. This cannot be undone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete all", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Human-readable size.
 *
 * Binary units, matching the file manager and the downloads screen, so the same
 * folder is not reported as two different sizes in two places.
 */
internal fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024 -> "%.0f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}
