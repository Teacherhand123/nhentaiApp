package com.example.nhentai.ui.feature.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.domain.model.AuthSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Devices currently signed in on the account.
 *
 * The current device is listed but not revocable: signing *it* out is what the
 * sign-out button on the previous screen does, and doing it from a list entry
 * would be a confusing duplicate that also has to unwind the local state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    state: SessionsUiState,
    onRevoke: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        // No back arrow: the system back gesture leaves this screen, and it is
        // on the back stack so that gesture returns to Settings.
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.settings_signed_in_devices)) })
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.isLoading && state.sessions.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                state.error != null && state.sessions.isEmpty() -> {
                    Box(
                        Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            state.error.text(),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                else -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        state.error?.let { error ->
                            item {
                                Text(
                                    error.text(),
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        items(state.sessions, key = { it.id }) { session ->
                            SessionRow(session = session, onRevoke = onRevoke)
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionRow(session: AuthSession, onRevoke: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    deviceLabel(session.userAgent),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (session.current) {
                    Text(
                        stringResource(R.string.sessions_this_device),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            session.ipAddress?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.sessions_signed_in_at, formatEpoch(session.createdAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!session.current) {
            TextButton(onClick = { onRevoke(session.id) }) {
                Text(stringResource(R.string.action_sign_out))
            }
        }
    }
}

/**
 * Short human label for a raw user-agent string.
 *
 * User agents are long and unreadable; the point of this list is to recognise
 * which device is which, so a rough platform guess beats the full string. It is
 * `@Composable` because the guessed label is a translated string.
 */
@Composable
private fun deviceLabel(userAgent: String?): String = when {
    userAgent.isNullOrBlank() -> stringResource(R.string.sessions_unknown_device)
    userAgent.contains("Android", ignoreCase = true) ->
        stringResource(R.string.sessions_device_android)
    userAgent.contains("iPhone", ignoreCase = true) ->
        stringResource(R.string.sessions_device_iphone)
    userAgent.contains("iPad", ignoreCase = true) ->
        stringResource(R.string.sessions_device_ipad)
    userAgent.contains("Windows", ignoreCase = true) ->
        stringResource(R.string.sessions_device_windows)
    userAgent.contains("Macintosh", ignoreCase = true) ->
        stringResource(R.string.sessions_device_mac)
    userAgent.contains("Linux", ignoreCase = true) ->
        stringResource(R.string.sessions_device_linux)
    // An unrecognised agent falls back to the raw string: it is the only thing
    // that might mean something to the user, and there is no translation for it.
    else -> userAgent.take(40)
}

private fun formatEpoch(epochSeconds: Long): String {
    val formatter = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    // The API reports seconds; Date expects milliseconds.
    return formatter.format(Date(epochSeconds * 1000))
}
