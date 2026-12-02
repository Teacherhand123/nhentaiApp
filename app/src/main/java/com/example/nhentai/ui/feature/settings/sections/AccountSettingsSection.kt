package com.example.nhentai.ui.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.domain.model.AuthState
import com.example.nhentai.domain.model.CurrentUser
import com.example.nhentai.ui.feature.settings.account.AuthUiState
import com.example.nhentai.ui.feature.settings.account.Avatar
import com.example.nhentai.ui.feature.settings.components.SettingsDivider
import com.example.nhentai.ui.feature.settings.components.SettingsRow
import com.example.nhentai.ui.feature.settings.components.SettingsSection

/**
 * The account block inside Settings.
 *
 * Reads as one more group in a vertical list of groups, which is what Settings is.
 * The identity strip is the only part that is not a row -- a username, an avatar
 * and an id have no sensible "title + value" shape.
 */
@Composable
fun AccountSettingsSection(
    state: AuthUiState,
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // No title: the screen's own heading already says "Account".
    SettingsSection(title = null, modifier = modifier) {
        when (val authState = state.authState) {
            // Still validating a stored token: show a placeholder rather than the
            // signed-out prompt, which would flash and then disappear.
            AuthState.Unknown -> CheckingRow()

            AuthState.SignedOut -> SignedOutContent(
                sessionExpired = false,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
            )

            AuthState.Expired -> SignedOutContent(
                // Distinguishing this from SignedOut matters: "your session ended"
                // tells the user something they did not know, where a bare sign-in
                // form looks like they were never signed in.
                sessionExpired = true,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
            )

            is AuthState.SignedIn -> SignedInContent(
                user = authState.user,
                isBusy = state.isBusy,
                onSessionsClick = onSessionsClick,
                onApiKeysClick = onApiKeysClick,
                onSignOut = onSignOut,
            )
        }
    }
}

@Composable
private fun CheckingRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp))
        Text(stringResource(R.string.account_checking), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SignedOutContent(
    sessionExpired: Boolean,
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(
                if (sessionExpired) R.string.account_session_ended else R.string.account_not_signed_in,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(
                if (sessionExpired) {
                    R.string.account_session_ended_desc
                } else {
                    R.string.account_signed_out_desc
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onSignInClick) { Text(stringResource(R.string.action_sign_in)) }
            OutlinedButton(onClick = onRegisterClick) {
                Text(stringResource(R.string.action_register))
            }
        }
    }
}

@Composable
private fun SignedInContent(
    user: CurrentUser,
    isBusy: Boolean,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column {
        // The identity strip first, then ordinary rows: what the account *is*,
        // before what can be done to it.
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(url = user.avatarUrl, fallbackInitial = user.username.firstOrNull())
            Column {
                Text(user.username, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.account_id, user.id),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.settings_signed_in_devices),
            icon = Icons.Outlined.Devices,
            onClick = onSessionsClick,
        )

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.settings_api_keys),
            icon = Icons.Outlined.Key,
            onClick = onApiKeysClick,
        )

        SettingsDivider()

        SettingsRow(
            title = stringResource(R.string.action_sign_out),
            icon = Icons.AutoMirrored.Filled.Logout,
            enabled = !isBusy,
            onClick = onSignOut,
        )
    }
}
