package com.example.nhentai.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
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

    /**
     * Downloads.
     *
     * Replaces the search tab: searching now starts from the box at the top of
     * Home, which is where a query is typed and therefore where it belongs.
     */
    data object Downloads : Destination {
        override val route: String = "downloads"
    }

    /**
     * Search results, opened from the box on Home or from a tag on a detail
     * screen.
     *
     * A pushed destination rather than a tab: back has to return to whatever
     * started the search, whether that is Home or the gallery a tag was tapped on.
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
     * Gallery detail.
     *
     * [ARG_OFFLINE] marks a gallery opened from the downloads screen. That screen
     * exists to read what is on disk, so its detail view leaves out everything that
     * needs the network -- related galleries above all, which would be a strip of
     * blank covers offline.
     */
    data object GalleryDetail {
        const val ARG_GALLERY_ID = "gallery_id"
        const val ARG_OFFLINE = "offline"
        val route: String = "gallery/{$ARG_GALLERY_ID}?$ARG_OFFLINE={$ARG_OFFLINE}"

        fun createRoute(galleryId: Long, offline: Boolean = false): String =
            "gallery/$galleryId?$ARG_OFFLINE=$offline"
    }

    /**
     * Full-screen reader.
     *
     * [ARG_OFFLINE] mirrors the flag on [GalleryDetail]: a gallery opened from the
     * downloads screen is read from its saved pages and never from the network, so
     * it works with the radio off and does not spend traffic on what is already on
     * disk. A gallery opened from anywhere else streams from the CDN as before.
     */
    data object Reader {
        const val ARG_GALLERY_ID = "gallery_id"
        const val ARG_PAGE = "page"
        const val ARG_OFFLINE = "offline"

        val route: String =
            "reader/{$ARG_GALLERY_ID}?$ARG_PAGE={$ARG_PAGE}&$ARG_OFFLINE={$ARG_OFFLINE}"

        fun createRoute(galleryId: Long, page: Int = 1, offline: Boolean = false): String =
            "reader/$galleryId?$ARG_PAGE=$page&$ARG_OFFLINE=$offline"
    }
}

/** Destinations rendered as items of the bottom navigation bar. */
enum class TopLevelDestination(
    val destination: Destination,
    val labelResId: Int,
    val icon: ImageVector,
) {
    HOME(Destination.Home, com.example.nhentai.R.string.nav_home, Icons.Outlined.Home),
    DOWNLOADS(
        Destination.Downloads,
        com.example.nhentai.R.string.nav_downloads,
        Icons.Outlined.Download,
    ),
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
