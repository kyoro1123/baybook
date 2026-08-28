package com.example.readio.ui.navigation

import androidx.compose.runtime.Composable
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

@Composable
fun ReadioNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = Screen.Library.route) {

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
        ) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            ReaderScreen(
                onBack = { navController.popBackStack() },
                onBookDetails = { navController.navigate(Screen.Book.createRoute(bookId)) },
            )
        }

        composable(
            route = Screen.Book.route,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            BookScreen(
                onBack = { navController.popBackStack() },
                onDeleted = { navController.popBackStack(Screen.Library.route, inclusive = false) },
                onRead = { chapterId ->
                    navController.navigate(Screen.Reader.createRoute(bookId, chapterId))
                },
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
