package com.abasing.airslice.presentation.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import com.abasing.airslice.presentation.ui.screens.LiveCameraScreen
import com.abasing.airslice.presentation.ui.screens.SettingsScreen

@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController()
) {
    // iOS modal feel for the settings sheet: settings slides in from the
    // right and slides back out to the right (a true frame-reverse), but the
    // home screen underneath stays completely still. An earlier variant let
    // home drift/fade along, which re-triggered the slide animation on every
    // section (shared folders, connected devices) each time settings closed —
    // the content visibly "replayed" itself for a change that did not need
    // it. With a static home layer the lists never re-animate on return.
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
            // Keep home static while settings covers it.
            ExitTransition.KeepUntilTransitionsFinished
        },
        popEnterTransition = {
            // Home snaps back to full visibility instantly (it never visually
            // moved) while settings slides out to the right — no re-triggered
            // motion on any of its sections.
            EnterTransition.None
        },
        popExitTransition = {
            slideOutHorizontally(slideSpec) { full -> full } + fadeOut(fadeOutSpec)
        }
    ) {
        composable("home") {
            HomeScreen(
                onOpenSettings = {
                    navController.navigate("settings")
                },
                onOpenLiveCamera = {
                    navController.navigate("live-camera")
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
        composable("live-camera") {
            LiveCameraScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
