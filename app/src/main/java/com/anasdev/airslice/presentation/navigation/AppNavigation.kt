package com.anasdev.airslice.presentation.navigation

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
import com.anasdev.airslice.presentation.ui.screens.HomeScreen
import com.anasdev.airslice.presentation.ui.screens.SettingsScreen

@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController()
) {
    // iOS push/pop feel: each screen travels the full window width with the
    // same iOS curve, so closing is the exact mirrored frame of opening — no
    // fade, no partial-distance mush. Full-width offsets are pinned explicitly
    // (±100%) instead of container fractions so the pop always retraces the
    // push path on every device width.
    val spec = tween<IntOffset>(durationMillis = 300, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = {
            slideInHorizontally(animationSpec = spec) { full -> full }
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = spec) { full -> -full / 3 }
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = spec) { full -> -full / 3 }
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = spec) { full -> full }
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
