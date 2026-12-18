package com.example.readio.ui.navigation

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
import com.example.readio.ui.book.BookScreen
import com.example.readio.ui.library.LibraryScreen
import com.example.readio.ui.reader.ReaderScreen
import com.example.readio.ui.settings.SettingsScreen
import com.example.readio.ui.theme.Palette

/**
 * Push and pop as iOS does them: the new screen slides in from the trailing edge while
 * the one beneath drifts back a third of the way, so depth reads as depth.
 */
private const val PUSH_MS = 380
private val easing = FastOutSlowInEasing

@Composable
fun ReadioNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(
        navController = navController,
        startDestination = Screen.Library.route,
        modifier = Modifier.fillMaxSize().background(Palette.Background),
        enterTransition = { slideInHorizontally(tween(PUSH_MS, easing = easing)) { it } },
        exitTransition = {
            slideOutHorizontally(tween(PUSH_MS, easing = easing)) { -it / 3 } + fadeOut(tween(PUSH_MS), 0.6f)
        },
        popEnterTransition = {
            slideInHorizontally(tween(PUSH_MS, easing = easing)) { -it / 3 } + fadeIn(tween(PUSH_MS), 0.6f)
        },
        popExitTransition = { slideOutHorizontally(tween(PUSH_MS, easing = easing)) { it } },
    ) {

        composable(Screen.Library.route) {
            LibraryScreen(
                onBookOpen = { bookId -> navController.navigate(Screen.Reader.createRoute(bookId)) },
                onBookDetails = { bookId -> navController.navigate(Screen.Book.createRoute(bookId)) },
                onSettingsOpen = { navController.navigate(Screen.Settings.route) },
            )
        }

        composable(
            route = Screen.Reader.route,
            arguments = listOf(
                navArgument("bookId") { type = NavType.StringType },
                navArgument("startChapterId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) {
            ReaderScreen(
                onBack = { navController.popBackStack() },
                onBookDetails = { bookId -> navController.navigate(Screen.Book.createRoute(bookId)) },
                onModels = { navController.navigate(Screen.Settings.route) },
            )
        }

        composable(
            route = Screen.Book.route,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) {
            BookScreen(onBack = { navController.popBackStack() })
        }

        composable(Screen.Settings.route) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
