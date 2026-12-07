package com.abasing.airslice.presentation

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.presentation.navigation.AppNavigation
import com.abasing.airslice.presentation.state.HomeViewModel
import com.abasing.airslice.presentation.state.SettingsViewModel
import com.abasing.airslice.presentation.ui.theme.AirSliceTheme
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.airSliceThemeState
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val homeViewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settingsState by settingsViewModel.uiState.collectAsState()

            val homeState by homeViewModel.uiState.collectAsState()

            // Dynamic Per-App Locale Application
            LaunchedEffect(settingsState.appLanguage) {
                val localeList = if (settingsState.appLanguage == AppLanguage.SYSTEM) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(settingsState.appLanguage.code)
                }
                AppCompatDelegate.setApplicationLocales(localeList)
            }

            // Keep Screen On While Server is Active
            LaunchedEffect(settingsState.keepScreenOn, homeState.serverStatus) {
                if (settingsState.keepScreenOn && (homeState.serverStatus == ServerStatus.RUNNING)) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Dynamic Theme Resolution
            val isDarkTheme = when (settingsState.appTheme) {
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
                AppTheme.SYSTEM -> isSystemInDarkTheme()
            }

            // The theme GLIDES instead of snapping: one animated fraction
            // drives both the palette and the Material scheme through a
            // per-channel lerp. A pick that does not change the effective
            // mode (Light → System while the system is light, and the mirror
            // case for dark) keeps the animation target where it already is,
            // so the app no longer "refreshes" for nothing.
            val themeFraction by animateFloatAsState(
                targetValue = if (isDarkTheme) 1f else 0f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                label = "themeShift"
            )
            val themeState = airSliceThemeState(themeFraction)

            // Status bar icons follow the app theme, not the system theme —
            // otherwise picking Light leaves dark icons on a light canvas.
            val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
            windowInsetsController.isAppearanceLightStatusBars = !isDarkTheme
            windowInsetsController.isAppearanceLightNavigationBars = !isDarkTheme

            AirSliceTheme(darkTheme = isDarkTheme, themeState = themeState) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppColors.canvas)
                ) {
                    AppNavigation()
                }
            }
        }
    }
}
