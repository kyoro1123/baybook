package app.baybook.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.baybook.ui.design.BackdropHost
import app.baybook.ui.design.PANEL_MOTION_MS
import app.baybook.ui.library.LibraryScreen
import app.baybook.ui.reader.ReaderScreen
import app.baybook.ui.settings.SettingsScreen
import app.baybook.ui.theme.Palette

/**
 * Push and pop as iOS does them: the new screen slides in from the trailing edge while
 * the one beneath drifts back a third of the way, so depth reads as depth.
 */
private val easing = FastOutSlowInEasing

/**
 * Goes somewhere only from the screen in use. While one screen gives way to another both
 * still take touches: a second tap on back took the shelf away too and left an empty window.
 */
private inline fun NavBackStackEntry.ifInUse(go: () -> Unit) {
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) go()
}

@Composable
fun NavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(
        navController = navController,
        startDestination = Screen.Library.route,
        modifier = Modifier.fillMaxSize().background(Palette.Background),
        enterTransition = { slideInHorizontally(tween(PANEL_MOTION_MS, easing = easing)) { it } },
        exitTransition = {
            slideOutHorizontally(tween(PANEL_MOTION_MS, easing = easing)) { -it / 3 } + fadeOut(tween(PANEL_MOTION_MS), 0.6f)
        },
        popEnterTransition = {
            slideInHorizontally(tween(PANEL_MOTION_MS, easing = easing)) { -it / 3 } + fadeIn(tween(PANEL_MOTION_MS), 0.6f)
        },
        popExitTransition = { slideOutHorizontally(tween(PANEL_MOTION_MS, easing = easing)) { it } },
    ) {
        composable(Screen.Library.route) { entry ->
            BackdropHost {
                LibraryScreen(
                    onBookOpen = { bookId -> entry.ifInUse { navController.navigate(Screen.Reader.createRoute(bookId)) } },
                    onSettingsOpen = { entry.ifInUse { navController.navigate(Screen.Settings.route) } },
                )
            }
        }

        composable(
            route = Screen.Reader.route,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) { entry ->
            BackdropHost {
                ReaderScreen(
                    onBack = { entry.ifInUse { navController.popBackStack() } },
                    onModels = { entry.ifInUse { navController.navigate(Screen.Settings.route) } },
                )
            }
        }

        composable(Screen.Settings.route) { entry ->
            BackdropHost { SettingsScreen(onBack = { entry.ifInUse { navController.popBackStack() } }) }
        }
    }
}
