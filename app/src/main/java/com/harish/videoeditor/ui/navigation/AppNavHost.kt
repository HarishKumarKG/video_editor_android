package com.harish.videoeditor.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.harish.videoeditor.ui.editor.EditorScreen
import com.harish.videoeditor.ui.home.HomeScreen

/** Two screens: Home and the editor. */
@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = HOME,
        enterTransition = { fadeIn(tween(220)) },
        exitTransition = { fadeOut(tween(150)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(180)) }
    ) {
        composable(HOME) {
            HomeScreen(onOpenEditor = { nav.navigate(EDITOR) { launchSingleTop = true } })
        }
        composable(EDITOR) {
            EditorScreen(onBack = { nav.popBackStack(HOME, inclusive = false) })
        }
    }
}

private const val HOME = "home"
private const val EDITOR = "editor"
