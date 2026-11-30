package com.example.nhentai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.nhentai.data.preferences.ThemeMode
import com.example.nhentai.data.preferences.ThemeSettings

/**
 * The app's theme.
 *
 * Every screen is wrapped in this, and its colours come from one accent colour the
 * user picks. Nothing here reads the store directly -- the caller passes the
 * settings in, so a preview can render any theme without touching DataStore.
 */
@Composable
fun NhentaiTheme(
    settings: ThemeSettings = ThemeSettings(),
    darkTheme: Boolean = when (settings.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    },
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(
            accent = settings.accent,
            dark = darkTheme,
            neutralSurfaces = settings.neutralSurfaces,
        ),
        typography = NhentaiTypography,
        content = content,
    )
}

/**
 * Builds the scheme for an accent, cached so recomposition does not re-derive it.
 *
 * The derivation is a binary search per colour role -- cheap, but not something to
 * repeat on every one of the many recompositions a scroll produces.
 */
@Composable
fun colorSchemeFor(
    accent: Color,
    dark: Boolean,
    neutralSurfaces: Boolean,
) = androidx.compose.runtime.remember(accent, dark, neutralSurfaces) {
    if (dark) {
        AccentPalette.dark(accent, neutralSurfaces)
    } else {
        AccentPalette.light(accent, neutralSurfaces)
    }
}
