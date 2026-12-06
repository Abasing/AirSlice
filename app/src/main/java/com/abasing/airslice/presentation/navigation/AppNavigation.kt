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
    // iOS push/pop feel with a TRUE mirror: every direction uses the same
    // symmetric ease-in-out curve and the same duration, so closing is the
    // exact frame-reverse of opening. The previous pair of curves (a
    // decelerating enter + an accelerating exit) made the close feel broken:
    // the incoming home screen raced ahead while settings barely moved and
    // then vanished — users read it as the screen "going inside" instead of
    // sliding back out to the right.
    val navSpec = tween<IntOffset>(
        durationMillis = 340,
        easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    )

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = {
            slideInHorizontally(animationSpec = navSpec) { full -> full }
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = navSpec) { full -> -full / 3 }
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = navSpec) { full -> -full / 3 }
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = navSpec) { full -> full }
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
