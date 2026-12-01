package com.example.nhentai.ui.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources

/**
 * Re-points [LocalResources] at a copy that resolves in the chosen language.
 *
 * # Why overriding `LocalConfiguration` is not enough
 *
 * `stringResource` looks its locale up in the **resources**, not in
 * `LocalConfiguration`. Overriding the configuration alone therefore changes
 * nothing visible: the value tree says `[en]`, every `LocalConfiguration.locales`
 * read agrees, and every `stringResource` still comes back in the device's
 * language. A build of this app shipped that bug until it was tried on a
 * Chinese-locale handset.
 *
 * # Why overriding `LocalContext` is worse
 *
 * Substituting a context from `createConfigurationContext` does fix the strings,
 * and breaks everything else: that context is a bare `ContextImpl` with no
 * activity behind it, so `hiltViewModel()` rejects it with "Expected an activity
 * context for creating a HiltViewModelFactory". Every screen reaches its view
 * models that way, and the navigation graph failed to compose at all.
 *
 * Overriding only [LocalResources] leaves `LocalContext` -- and therefore Hilt --
 * intact, while the strings follow the choice.
 */
@Composable
fun ProvideLocalizedResources(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val base = LocalResources.current

    // Keyed on the configuration so the copy is rebuilt when the language changes
    // (or the device rotates), not on every recomposition. Rebuilding allocates a
    // whole Resources object, which is not something to do per frame.
    val localized = remember(base, configuration, context) {
        context.createConfigurationContext(configuration).resources
    }

    CompositionLocalProvider(LocalResources provides localized, content = content)
}

/** Rebuilds a [Configuration] with the given BCP-47 tag, for the remember key. */
internal fun Configuration.withLocaleTag(tag: String): Configuration =
    Configuration(this).apply { setLocale(java.util.Locale.forLanguageTag(tag)) }
