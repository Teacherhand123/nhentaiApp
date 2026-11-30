package com.example.nhentai.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.BuildConfig
import com.example.nhentai.ui.feature.settings.account.AccountEffect
import com.example.nhentai.ui.feature.settings.account.AccountScreen
import com.example.nhentai.ui.feature.settings.account.AccountSection
import com.example.nhentai.ui.feature.settings.account.AccountViewModel
import kotlinx.coroutines.launch

/**
 * Settings root: the account block plus version info.
 *
 * Sub-screens are separate navigation destinations, not branches of a `when`
 * here. That is what lets the system back gesture walk them one level at a time.
 */
@Composable
fun SettingsRoute(
    onSignInClick: () -> Unit,
    onRegisterClick: () -> Unit,
    onSessionsClick: () -> Unit,
    onApiKeysClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AccountEffect.Message -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Settings") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountSection(
                state = uiState,
                onSignInClick = onSignInClick,
                onRegisterClick = onRegisterClick,
                onSessionsClick = onSessionsClick,
                onApiKeysClick = onApiKeysClick,
                // Signing out stays on this screen, so the confirmation has to be
                // shown here rather than by whoever navigated in.
                onSignOut = { viewModel.signOut() },
            )

            Text(
                "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
            )
        }
    }
}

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
            onFailure = { error = it.message ?: "Verification unavailable" },
        )
    }

    return siteKey to error
}
