package com.abasing.airslice.presentation.navigation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
    // iOS push/pop feel: each screen travels the full window width, so closing
    // is the exact mirrored frame of opening — no fade, no partial-distance
    // mush. The two curves are a matched pair: enters glide and settle
    // (decelerate), exits start calm and accelerate cleanly off-screen. Using
    // one heavily front-loaded curve for both made the CLOSE look broken —
    // most of the motion happened in the first 100 ms and read as an instant
    // vanish — which is exactly what users reported as "settings never closes
    // with an animation".
    val enterSpec = tween<IntOffset>(durationMillis = 350, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))
    val exitSpec = tween<IntOffset>(durationMillis = 350, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f))

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = {
            slideInHorizontally(animationSpec = enterSpec) { full -> full }
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = exitSpec) { full -> -full / 3 }
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = enterSpec) { full -> -full / 3 }
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = exitSpec) { full -> full }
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
