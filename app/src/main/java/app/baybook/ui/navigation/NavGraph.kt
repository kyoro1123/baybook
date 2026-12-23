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
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.baybook.ui.design.BackdropHost
import app.baybook.ui.library.LibraryScreen
import app.baybook.ui.reader.ReaderScreen
import app.baybook.ui.settings.SettingsScreen
import app.baybook.ui.theme.Palette
import app.baybook.ui.design.PANEL_MOTION_MS

/**
 * Push and pop as iOS does them: the new screen slides in from the trailing edge while
 * the one beneath drifts back a third of the way, so depth reads as depth.
 */
private val easing = FastOutSlowInEasing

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
        composable(Screen.Library.route) {
            BackdropHost {
                LibraryScreen(
                    onBookOpen = { bookId -> navController.navigate(Screen.Reader.createRoute(bookId)) },
                    onSettingsOpen = { navController.navigate(Screen.Settings.route) },
                )
            }
        }

        composable(
            route = Screen.Reader.route,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) {
            BackdropHost {
                ReaderScreen(
                    onBack = { navController.popBackStack() },
                    onModels = { navController.navigate(Screen.Settings.route) },
                )
            }
        }

        composable(Screen.Settings.route) {
            BackdropHost { SettingsScreen(onBack = { navController.popBackStack() }) }
        }
    }
}
