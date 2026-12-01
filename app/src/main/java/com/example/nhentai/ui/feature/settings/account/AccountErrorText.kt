package com.example.nhentai.ui.feature.settings.account

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.nhentai.R

/**
 * The account section's failure cases, as text.
 *
 * Shared by the three screens that can show one -- the sign-in form, the session
 * list and the API-key list -- because they all fail for the same handful of
 * reasons, and a second copy of this mapping is how the phrasing drifts apart.
 */
@Composable
fun AccountError.text(): String = when (this) {
    is AccountError.TooManySeconds -> stringResource(R.string.account_err_too_many_seconds, seconds)
    AccountError.TooMany -> stringResource(R.string.account_err_too_many)
    AccountError.SignInFailed -> stringResource(R.string.account_err_sign_in_failed)
    AccountError.Network -> stringResource(R.string.account_err_network)
    AccountError.Server -> stringResource(R.string.account_err_server)
    AccountError.Generic -> stringResource(R.string.account_err_generic)
}

/**
 * The snackbar text for each success.
 *
 * A map rather than one call per event: the strings have to be resolved during
 * composition, and an effect that fired mid-rebuild would otherwise mix two
 * languages.
 */
@Composable
fun accountMessageTexts(): Map<AccountMessage, String> = mapOf(
    AccountMessage.SignedIn to stringResource(R.string.account_msg_signed_in),
    AccountMessage.Created to stringResource(R.string.account_msg_created),
    AccountMessage.SignedOut to stringResource(R.string.account_msg_signed_out),
    AccountMessage.SignedOutEverywhere to stringResource(R.string.account_msg_signed_out_all),
    AccountMessage.DeviceSignedOut to stringResource(R.string.account_msg_device_signed_out),
    AccountMessage.KeyRevoked to stringResource(R.string.account_msg_key_revoked),
)
