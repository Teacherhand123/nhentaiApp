package com.example.nhentai.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.nhentai.R
import java.util.Locale

/**
 * Human-readable size.
 *
 * Binary units, matching what a file manager shows, so the number the user sees on
 * a card agrees with the one they see when they go looking for the folder.
 *
 * Composed rather than a plain function because the unit suffix is part of the
 * translation: the figures are locale-independent but "512 MB" and "Unlimited"
 * are not. Two copies of this used to exist -- one on the downloads screen, one in
 * the storage section -- and they had already started to drift.
 */
@Composable
fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> stringResource(R.string.unit_bytes_zero)
    bytes < 1024 -> stringResource(R.string.unit_bytes, bytes)
    bytes < 1024L * 1024 ->
        stringResource(R.string.unit_kilobytes, formatDecimal(bytes / 1024.0, 0))

    bytes < 1024L * 1024 * 1024 ->
        stringResource(R.string.unit_megabytes, formatDecimal(bytes / (1024.0 * 1024), 1))

    else ->
        stringResource(R.string.unit_gigabytes, formatDecimal(bytes / (1024.0 * 1024 * 1024), 2))
}

/**
 * Rounds to [decimals] places with a fixed, dot decimal separator.
 *
 * `Locale.ROOT` rather than the user's locale: this is a *number*, and feeding it
 * through `String.format` unqualified produced a comma decimal separator in most of
 * Europe -- so "1,5 MB" was then embedded into a string resource whose own text may
 * assume either. The unit is translated; the digits stay machine-like.
 */
private fun formatDecimal(value: Double, decimals: Int): String =
    String.format(Locale.ROOT, "%.${decimals}f", value)
