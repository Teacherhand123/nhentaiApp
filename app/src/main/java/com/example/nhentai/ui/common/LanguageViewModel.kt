package com.example.nhentai.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nhentai.data.preferences.AppLanguage
import com.example.nhentai.data.preferences.LanguagePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the interface language for the whole app.
 *
 * Scoped to the activity, exactly like [com.example.nhentai.ui.theme.ThemeViewModel]:
 * the language is applied above the navigation graph, and the settings screen that
 * changes it must be writing to the same instance the root is reading from.
 */
@HiltViewModel
class LanguageViewModel @Inject constructor(
    private val preferences: LanguagePreferences,
) : ViewModel() {

    /**
     * The chosen language.
     *
     * Eagerly collected, not `WhileSubscribed`: the very first frame should already
     * be drawn in the stored language. A lazy subscription would render one frame
     * in English and then swap, which is visible as a flash of the wrong text on
     * every cold start.
     */
    val language: StateFlow<AppLanguage> = preferences.language
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppLanguage.ENGLISH,
        )

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { preferences.setLanguage(language) }
    }
}
