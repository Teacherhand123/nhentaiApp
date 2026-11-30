package com.example.nhentai.ui.feature.settings.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.nhentai.domain.model.AuthState
import com.example.nhentai.domain.model.CurrentUser

/**
 * The account block inside Settings.
 *
 * Sits inline rather than on its own tab because it is something you configure
 * once and then forget, which is what Settings is for.
 */
@Composable
fun AccountSection(
    state: AuthUiState,
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            "Account",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        when (val authState = state.authState) {
            // Still validating a stored token: show a placeholder rather than the
            // signed-out prompt, which would flash and then disappear.
            AuthState.Unknown -> LoadingRow()

            AuthState.SignedOut -> SignedOutCard(
                sessionExpired = false,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
            )

            AuthState.Expired -> SignedOutCard(
                // Distinguishing this from SignedOut matters: "your session ended"
                // tells the user something they did not know, where a bare sign-in
                // form looks like they were never signed in.
                sessionExpired = true,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
            )

            is AuthState.SignedIn -> SignedInCard(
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
private fun LoadingRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp))
        Text("Checking account…", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SignedOutCard(
    sessionExpired: Boolean,
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (sessionExpired) "Your session ended" else "Not signed in",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (sessionExpired) {
                    "Sign in again to keep syncing favourites, comments and your blacklist."
                } else {
                    "Sign in to sync favourites, comment, and keep your blacklist across devices."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onSignInClick) { Text("Sign in") }
                OutlinedButton(onClick = onRegisterClick) { Text("Register") }
            }
        }
    }
}

@Composable
private fun SignedInCard(
    user: CurrentUser,
    isBusy: Boolean,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    onSignOut: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(url = user.avatarUrl, fallbackInitial = user.username.firstOrNull())
                Column {
                    Text(user.username, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "ID ${user.id}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            AccountAction("Signed-in devices", onSessionsClick)
            AccountAction("API keys", onApiKeysClick)

            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = onSignOut,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Sign out")
            }
        }
    }
}

/**
 * Round avatar, falling back to the first letter of the username.
 *
 * The API returns an empty string for accounts that never uploaded one, so a
 * blank URL is the normal case rather than an error.
 */
@Composable
fun Avatar(url: String, fallbackInitial: Char?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(CircleShape),
            )
        } else if (fallbackInitial != null) {
            Text(
                fallbackInitial.uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun AccountAction(label: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, modifier = Modifier.fillMaxWidth())
    }
}
