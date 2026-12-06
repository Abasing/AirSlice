package com.abasing.airslice.presentation.navigation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.abasing.airslice.presentation.ui.screens.HomeScreen
import com.abasing.airslice.presentation.ui.screens.SettingsScreen

@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController()
) {
    // iOS push/pop with a true frame-reverse mirror: settings slides in from
    // the right over home (which drifts left behind a soft fade), and closing
    // runs the exact opposite — settings slides back out to the right while
    // home fades back in. The fades kill the old "screen going inside" glitch
    // where the incoming destination momentarily covered the outgoing one.
    val slideSpec = tween<IntOffset>(
        durationMillis = 320,
        easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    )
    val fadeInSpec = tween<Float>(durationMillis = 280, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
    val fadeOutSpec = tween<Float>(durationMillis = 240, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = {
            slideInHorizontally(slideSpec) { full -> full } + fadeIn(fadeInSpec)
        },
        exitTransition = {
            slideOutHorizontally(slideSpec) { full -> -full / 3 } + fadeOut(fadeOutSpec, targetAlpha = 0.4f)
        },
        popEnterTransition = {
            slideInHorizontally(slideSpec) { full -> -full / 3 } + fadeIn(fadeInSpec, initialAlpha = 0.4f)
        },
        popExitTransition = {
            slideOutHorizontally(slideSpec) { full -> full } + fadeOut(fadeOutSpec)
        }
    ) {
        composable("home") {
            HomeScreen(
                onOpenSettings = {
                    navController.navigate("settings")
                }
            )
        }
        composable("settings") {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
