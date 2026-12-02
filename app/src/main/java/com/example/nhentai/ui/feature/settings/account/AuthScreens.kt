package com.example.nhentai.ui.feature.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.ui.component.TurnstileCaptcha

/**
 * Shared layout for sign-in and registration.
 *
 * The two screens differ only in which fields they collect, so the captcha
 * handling -- the part that actually has rules -- lives here rather than being
 * written twice and drifting apart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthFormScreen(
    title: String,
    submitLabel: String,
    isBusy: Boolean,
    error: String?,
    siteKey: String?,
    siteKeyError: String?,
    onSubmit: (captchaToken: String) -> Unit,
    modifier: Modifier = Modifier,
    fields: @Composable () -> Unit,
) {
    // The token is held here rather than in the ViewModel: it is single-use, tied
    // to this WebView instance, and must not survive the composable that owns it.
    var captchaToken by remember { mutableStateOf<String?>(null) }
    var captchaError by remember { mutableStateOf<String?>(null) }
    // The submit label with an ellipsis while the request is in flight. Built once
    // here rather than inline, so the apostrophe-free form is used everywhere.
    val busyLabel = stringResource(R.string.auth_busy_label, submitLabel)

    Scaffold(
        modifier = modifier,
        // No navigation icon.
        //
        // The app is edge to edge and the system back gesture is the expected way
        // out of a screen; an extra arrow in the bar would be a second, redundant
        // affordance for the same action.
        topBar = { TopAppBar(title = { Text(title) }) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            fields()

            Spacer(Modifier.height(4.dp))

            // The captcha is only rendered once the server has told us which
            // widget to build; until then there is nothing to show but a hint.
            when {
                siteKey != null -> {
                    Text(
                        stringResource(R.string.auth_verification_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    // Keyed on the site key so a new key produces a fresh WebView
                    // and therefore a fresh token.
                    TurnstileCaptcha(
                        siteKey = siteKey,
                        onToken = { token ->
                            captchaToken = token
                            captchaError = null
                        },
                        onError = { code ->
                            captchaToken = null
                            // Kept as the substitution source for the error below:
                            // the captcha callback is not composable, so the code
                            // is stored and formatted by the `Text` that shows it.
                            captchaError = code
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                siteKeyError != null -> {
                    Text(
                        siteKeyError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // `size`, not `height`.
                        //
                        // An indicator is meant to be circular, so both dimensions
                        // have to be pinned. Constraining only the height left the
                        // width at its default and drew a 16dp-tall ellipse that
                        // spun like a squashed ring -- the same mistake the submit
                        // button used to make, and just as much a glitch.
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            stringResource(R.string.auth_preparing_verification),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            captchaError?.let { code ->
                Text(
                    stringResource(R.string.auth_err_verification_failed, code),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Button(
                onClick = { captchaToken?.let(onSubmit) },
                // Disabled until a token exists: submitting without one is
                // guaranteed to fail and would spend a rate-limit slot.
                enabled = !isBusy && captchaToken != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Text, not a spinner.
                //
                // The spinner was constrained by height only, so it stretched to the
                // button's full width and rendered as a rotating ellipse -- which
                // reads as a glitch rather than as progress. The dots say the same
                // thing without any shape to get wrong, and the line below already
                // explains why it takes a moment.
                Text(if (isBusy) busyLabel else submitLabel)
            }

            if (isBusy) {
                Text(
                    stringResource(R.string.auth_busy_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Sign-in fields. */
@Composable
fun SignInFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { Text(stringResource(R.string.field_username_or_email)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChange,
        label = { Text(stringResource(R.string.field_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Registration fields. */
@Composable
fun RegisterFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { Text(stringResource(R.string.field_username)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = email,
        onValueChange = onEmailChange,
        label = { Text(stringResource(R.string.field_email)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChange,
        label = { Text(stringResource(R.string.field_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = confirmPassword,
        onValueChange = onConfirmPasswordChange,
        label = { Text(stringResource(R.string.field_confirm_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
