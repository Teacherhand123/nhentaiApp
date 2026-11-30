package com.example.nhentai.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.preferences.ThemeMode
import com.example.nhentai.data.preferences.ThemePreferences
import com.example.nhentai.data.preferences.ThemeSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the theme for the whole app.
 *
 * Scoped to the activity so the settings survive every screen change, and so the
 * theme can be applied above the navigation graph -- changing the accent must not
 * wait for a screen to be recomposed into existence.
 */
@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val preferences: ThemePreferences,
) : ViewModel() {

    /**
     * The current theme.
     *
     * Eagerly collected rather than `WhileSubscribed`: the very first frame should
     * already use the user's accent, and a late switch would flash the default
     * colour on every launch.
     */
    val settings: StateFlow<ThemeSettings> = preferences.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = ThemeSettings(),
        )

    fun setAccent(color: Color) {
        viewModelScope.launch { preferences.setAccent(color) }
    }

    fun setMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setMode(mode) }
    }

    fun setNeutralSurfaces(enabled: Boolean) {
        viewModelScope.launch { preferences.setNeutralSurfaces(enabled) }
    }
}
