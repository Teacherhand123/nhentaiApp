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
 * Exposes the interface language to whatever needs to read or change it.
 *
 * # The root and the settings screen do not share an instance
 *
 * `hiltViewModel()` resolves against the nearest `ViewModelStoreOwner`. At the
 * root -- `MainActivity`, outside the `NavHost` -- that is the activity, so this
 * copy lives as long as the app and is what applies the language above the
 * navigation graph. Inside a destination it is that `NavBackStackEntry`, so the
 * settings screen gets a second, separate instance.
 *
 * What keeps them consistent is [LanguagePreferences], not identity: a change made
 * on the settings screen reaches the root because the DataStore emits to every
 * collector. Nothing here may rely on writing to "the same instance the root reads
 * from" -- there is no such instance -- and nothing may cache a language in a field
 * for the same reason.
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
