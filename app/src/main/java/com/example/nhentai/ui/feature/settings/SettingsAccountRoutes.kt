package com.example.nhentai.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.ui.feature.settings.account.AccountViewModel
import com.example.nhentai.ui.feature.settings.account.ApiKeysScreen
import com.example.nhentai.ui.feature.settings.account.SessionsScreen

/**
 * Signed-in devices destination.
 *
 * Loads on entry rather than at Settings level: the list is only useful while
 * this screen is visible, and fetching it earlier would spend a request for a
 * screen the user may never open.
 */
@Composable
fun SettingsSessionsRoute(
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.sessions.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadSessions()
    }

    SessionsScreen(
        modifier = modifier,
        state = state,
        onRevoke = viewModel::revokeSession,
    )
}

/** API keys destination. */
@Composable
fun SettingsApiKeysRoute(
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.apiKeys.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadApiKeys()
    }

    ApiKeysScreen(
        modifier = modifier,
        state = state,
        onCreate = viewModel::createApiKey,
        onDismissCreated = viewModel::dismissCreatedKey,
        onRevoke = viewModel::revokeApiKey,
    )
}
