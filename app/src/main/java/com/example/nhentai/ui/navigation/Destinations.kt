package com.example.nhentai.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every navigation destination in the app.
 *
 * Routes are declared here so that feature modules added later only extend this
 * sealed hierarchy instead of scattering string literals.
 */
sealed interface Destination {

    val route: String

    /** Top level destinations shown in the bottom navigation bar. */
    data object Home : Destination {
        override val route: String = "home"
    }

    data object Search : Destination {
        override val route: String = "search"
    }

    /**
     * Search, pre-filled with a query.
     *
     * A separate destination from [Search] rather than an optional argument on it:
     * tapping a tag on a detail screen is a push onto the back stack, and back has
     * to return to that detail screen. Folding it into the tab destination would
     * make the tab the target and lose the gallery underneath.
     *
     * The query is carried as a base64url string. The nhentai query syntax
     * contains `/`, `:`, `"` and `>`; percent-encoding it inside a path segment is
     * legal but the extra decode step is one more place to get wrong, and base64url
     * is safe in a path with no escaping at all.
     */
    data object SearchQuery : Destination {
        const val ARG_QUERY = "query"
        override val route: String = "search/{$ARG_QUERY}"

        fun createRoute(query: String): String {
            val encoded = android.util.Base64.encodeToString(
                query.toByteArray(Charsets.UTF_8),
                android.util.Base64.URL_SAFE or
                    android.util.Base64.NO_PADDING or
                    android.util.Base64.NO_WRAP,
            )
            return "search/$encoded"
        }

        fun decode(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return runCatching {
                String(
                    android.util.Base64.decode(
                        raw,
                        android.util.Base64.URL_SAFE or
                            android.util.Base64.NO_PADDING or
                            android.util.Base64.NO_WRAP,
                    ),
                    Charsets.UTF_8,
                )
            }.getOrDefault("")
        }
    }

    data object Favorites : Destination {
        override val route: String = "favorites"
    }

    data object Settings : Destination {
        override val route: String = "settings"
    }

    /**
     * Account sub-screens of Settings.
     *
     * Real navigation destinations rather than a `when` inside the Settings
     * composable: the system back gesture has to unwind them one at a time, and
     * that only works if they are genuinely on the back stack.
     */
    data object SettingsSignIn : Destination {
        override val route: String = "settings/sign-in"
    }

    data object SettingsRegister : Destination {
        override val route: String = "settings/register"
    }

    data object SettingsSessions : Destination {
        override val route: String = "settings/sessions"
    }

    data object SettingsApiKeys : Destination {
        override val route: String = "settings/api-keys"
    }

    /**
     * Detail destinations, not yet reachable from the UI.
     * Kept here as documentation of the intended graph.
     */
    data object GalleryDetail {
        const val ARG_GALLERY_ID = "gallery_id"
        val route: String = "gallery/{$ARG_GALLERY_ID}"

        fun createRoute(galleryId: Long): String = "gallery/$galleryId"
    }

    data object Reader {
        const val ARG_GALLERY_ID = "gallery_id"
        const val ARG_PAGE = "page"
        val route: String = "reader/{$ARG_GALLERY_ID}?$ARG_PAGE={$ARG_PAGE}"

        fun createRoute(galleryId: Long, page: Int = 1): String =
            "reader/$galleryId?$ARG_PAGE=$page"
    }
}

/** Destinations rendered as items of the bottom navigation bar. */
enum class TopLevelDestination(
    val destination: Destination,
    val labelResId: Int,
    val icon: ImageVector,
) {
    HOME(Destination.Home, com.example.nhentai.R.string.nav_home, Icons.Outlined.Home),
    SEARCH(Destination.Search, com.example.nhentai.R.string.nav_search, Icons.Outlined.Search),
    FAVORITES(
        Destination.Favorites,
        com.example.nhentai.R.string.nav_favorites,
        Icons.Outlined.FavoriteBorder,
    ),
    SETTINGS(
        Destination.Settings,
        com.example.nhentai.R.string.nav_settings,
        Icons.Outlined.Settings,
    ),
}
