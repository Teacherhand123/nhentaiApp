package com.example.nhentai.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.nhentai.ui.common.PlaceholderScreen
import com.example.nhentai.ui.common.StatusBarScrim
import com.example.nhentai.ui.feature.detail.DetailRoute
import com.example.nhentai.ui.feature.home.HomeRoute
import com.example.nhentai.ui.feature.reader.ReaderRoute
import com.example.nhentai.ui.navigation.BottomBar
import com.example.nhentai.ui.navigation.Destination
import com.example.nhentai.ui.navigation.TopLevelDestination
import com.example.nhentai.ui.navigation.rememberChromeVisibility
import com.example.nhentai.ui.navigation.shared.rememberSharedGalleryTransition
import com.example.nhentai.ui.navigation.detailEnter
import com.example.nhentai.ui.navigation.detailExit
import com.example.nhentai.ui.navigation.detailPopEnter
import com.example.nhentai.ui.navigation.detailPopExit
import com.example.nhentai.ui.navigation.tabEnter
import com.example.nhentai.ui.navigation.tabExit
import com.example.nhentai.ui.navigation.underneathEnter
import com.example.nhentai.ui.navigation.underneathExit

/**
 * Root composable: bottom navigation + navigation graph.
 *
 * Transitions are declared per destination so pushing a detail scales and fades
 * over the list, while switching bottom-bar tabs only cross-fades.
 */
@Composable
fun NhentaiApp(
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val sharedTransition = rememberSharedGalleryTransition()
    // Drives the bottom bar's fade-out while scrolling the content.
    val chrome = rememberChromeVisibility()

    // The bottom bar is hidden on immersive destinations such as the reader.
    val showBottomBar = currentDestination?.hierarchy?.any { dest ->
        TopLevelDestination.entries.any { it.destination.route == dest.route }
    } ?: true

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            // No automatic insets.
            //
            // Scaffold normally folds the status bar into `innerPadding`, and every
            // screen then applies that padding *and* its own insets, doubling the
            // top gap. Zeroing it here makes each destination responsible for
            // exactly one inset, and lets screens that draw edge to edge (the
            // detail cover) reach the top of the display.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomBar) {
                    BottomBar(
                        currentDestination = currentDestination,
                        visibility = chrome.fraction,
                        onSelect = navController::navigateToTopLevel,
                    )
                }
            },
        ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Destination.Home.route,
            // Only the bottom bar is reserved here; each screen adds its own top
            // inset because several of them draw under the status bar on purpose.
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            topLevelDestination(Destination.Home.route) {
                HomeRoute(
                    onGalleryClick = { galleryId, bounds ->
                        // Record the tapped card's geometry before navigating so the
                        // detail cover can grow out of exactly that rectangle.
                        sharedTransition.begin(galleryId, bounds)
                        navController.navigate(Destination.GalleryDetail.createRoute(galleryId))
                    },
                    chrome = chrome,
                )
            }

            topLevelDestination(Destination.Search.route) { PlaceholderScreen("Search") }
            topLevelDestination(Destination.Favorites.route) { PlaceholderScreen("Favorites") }
            topLevelDestination(Destination.Settings.route) { PlaceholderScreen("Settings") }

            composable(
                route = Destination.GalleryDetail.route,
                arguments = listOf(
                    navArgument(Destination.GalleryDetail.ARG_GALLERY_ID) {
                        type = NavType.LongType
                    },
                ),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                DetailRoute(
                    onBack = { navController.popBackStack() },
                    onReaderClick = { galleryId, page ->
                        navController.navigate(Destination.Reader.createRoute(galleryId, page))
                    },
                    onGalleryClick = { galleryId ->
                        navController.navigate(Destination.GalleryDetail.createRoute(galleryId))
                    },
                )
            }

            composable(
                route = Destination.Reader.route,
                arguments = listOf(
                    navArgument(Destination.Reader.ARG_GALLERY_ID) {
                        type = NavType.LongType
                    },
                    navArgument(Destination.Reader.ARG_PAGE) {
                        type = NavType.IntType
                        defaultValue = 1
                    },
                ),
                enterTransition = { detailEnter() },
                exitTransition = { detailExit() },
                popEnterTransition = { detailPopEnter() },
                popExitTransition = { detailPopExit() },
            ) {
                ReaderRoute()
            }
            }
        }

        // Drawn above the navigation graph so it tints whatever content is
        // scrolled underneath the status bar. Relies on Compose rather than
        // SystemBarStyle, which several OEM skins ignore.
        StatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

/**
 * A bottom-bar destination.
 *
 * Tab switches cross-fade instead of sliding, because the tabs are siblings
 * rather than a hierarchy. When a detail screen sits on top, the tab below uses
 * the sliding "underneath" treatment so the push reads as a layer.
 */
private fun androidx.navigation.NavGraphBuilder.topLevelDestination(
    route: String,
    content: @Composable () -> Unit,
) {
    composable(
        route = route,
        // Switching tabs is a sibling move, so it only cross-fades.
        // Being covered by (or revealed by) a detail screen slides instead,
        // which is what makes the push read as a new layer on top.
        enterTransition = { if (isOpeningFromDetail()) underneathEnter() else tabEnter },
        exitTransition = { if (isCoveredByDetail()) underneathExit() else tabExit },
        popEnterTransition = { underneathEnter() },
        popExitTransition = { underneathExit() },
        content = { content() },
    )
}

/** True when a detail route is being pushed on top of this destination. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isCoveredByDetail(): Boolean =
    targetState.destination.route?.startsWith(DETAIL_PREFIX) == true

/** True when a detail route is being popped, revealing this destination. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isOpeningFromDetail(): Boolean =
    initialState.destination.route?.startsWith(DETAIL_PREFIX) == true ||
        initialState.destination.route?.startsWith(READER_PREFIX) == true

private const val DETAIL_PREFIX = "gallery/"
private const val READER_PREFIX = "reader/"

/**
 * Navigates between top level destinations while keeping a single copy of each
 * destination on the back stack and preserving state.
 */
private fun NavHostController.navigateToTopLevel(target: TopLevelDestination) {
    navigate(target.destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}


