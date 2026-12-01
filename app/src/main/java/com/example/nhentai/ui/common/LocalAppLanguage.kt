package com.example.nhentai.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.nhentai.data.preferences.AppLanguage

/**
 * The language the interface is currently drawn in.
 *
 * `stringResource` already reads the locale out of `LocalConfiguration`, so this
 * exists for the places that need to *name* the current language rather than
 * translate a string -- the picker's own chips above all, which have to show both
 * options at once.
 *
 * Static rather than dynamic: it changes only when the user changes it, which
 * already recomposes the whole tree through `LocalConfiguration`, so there is
 * nothing to gain from finer-grained invalidation and a plain read is cheaper
 * everywhere else.
 */
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }
