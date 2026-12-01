package com.example.nhentai.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nhentai.R
import com.example.nhentai.ui.feature.settings.account.AccountViewModel
import com.example.nhentai.ui.feature.settings.account.AuthFormScreen
import com.example.nhentai.ui.feature.settings.account.RegisterFields
import com.example.nhentai.ui.feature.settings.account.SignInFields
import com.example.nhentai.ui.feature.settings.account.text

/**
 * Sign-in destination.
 *
 * Each sub-screen has its own entry on the back stack, so the back gesture
 * returns here and then to Settings rather than leaving Settings outright.
 *
 * No back arrow in the app bar: the app is edge to edge and relies on the system
 * back gesture, which is what the stack above exists to support.
 */
@Composable
fun SettingsSignInRoute(
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val (siteKey, siteKeyError) = rememberCaptchaSiteKey(viewModel)

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    // A successful sign-in flips the shared state; the screen reacts by leaving
    // rather than staying on a form that no longer applies.
    val isSignedIn = uiState.isSignedIn
    LaunchedEffect(isSignedIn) {
        if (isSignedIn) onSignedIn()
    }

    val title = stringResource(R.string.auth_title_sign_in)

    AuthFormScreen(
        modifier = modifier,
        title = title,
        submitLabel = title,
        isBusy = uiState.isBusy,
        error = uiState.error?.text(),
        siteKey = siteKey,
        siteKeyError = siteKeyError,
        onSubmit = { token -> viewModel.signIn(username, password, token) },
    ) {
        SignInFields(
            username = username,
            onUsernameChange = { username = it },
            password = password,
            onPasswordChange = { password = it },
        )
    }
}

/** Registration destination. */
@Composable
fun SettingsRegisterRoute(
    onRegistered: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val (siteKey, siteKeyError) = rememberCaptchaSiteKey(viewModel)

    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    val isSignedIn = uiState.isSignedIn
    LaunchedEffect(isSignedIn) {
        if (isSignedIn) onRegistered()
    }

    // Caught before submitting: registration allows three attempts an hour, and
    // spending one on a typo is a bad trade.
    val mismatch = confirmPassword.isNotEmpty() && password != confirmPassword

    // The local check wins over a server error: they cannot both be right, and
    // the mismatch is the one the user can fix right here.
    val error = if (mismatch) {
        stringResource(R.string.auth_err_password_mismatch)
    } else {
        uiState.error?.text()
    }

    AuthFormScreen(
        modifier = modifier,
        title = stringResource(R.string.auth_title_register),
        submitLabel = stringResource(R.string.action_register),
        isBusy = uiState.isBusy,
        error = error,
        siteKey = siteKey,
        siteKeyError = siteKeyError,
        onSubmit = { token -> viewModel.register(username, email, password, token) },
    ) {
        RegisterFields(
            username = username,
            onUsernameChange = { username = it },
            email = email,
            onEmailChange = { email = it },
            password = password,
            onPasswordChange = { password = it },
            confirmPassword = confirmPassword,
            onConfirmPasswordChange = { confirmPassword = it },
        )
    }
}
