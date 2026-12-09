package com.abasing.airslice.presentation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.lifecycle.lifecycleScope
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.domain.repository.SettingsRepository
import com.abasing.airslice.presentation.navigation.AppNavigation
import com.abasing.airslice.presentation.state.HomeViewModel
import com.abasing.airslice.presentation.state.SettingsViewModel
import com.abasing.airslice.presentation.ui.screens.AppLockGate
import com.abasing.airslice.presentation.ui.screens.OnboardingScreen
import com.abasing.airslice.presentation.ui.theme.AirSliceTheme
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.MotionPreferences
import com.abasing.airslice.presentation.ui.theme.airSliceThemeState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val homeViewModel: HomeViewModel by viewModels()

    @Inject
    lateinit var settingsRepository: SettingsRepository

    /** Battery Saver reduces nonessential motion and haptics while active. */
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            MotionPreferences.batterySaverActive = pm.isPowerSaveMode
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // The motion/haptics gates mirror the stored preferences and Battery
        // Saver. The receiver targets a protected system broadcast, so the
        // plain registerReceiver overload stays valid on current APIs.
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        MotionPreferences.batterySaverActive = pm?.isPowerSaveMode == true
        registerReceiver(powerSaveReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        lifecycleScope.launch {
            settingsRepository.getDisableAnimations().collectLatest { MotionPreferences.disableAnimations = it }
        }
        lifecycleScope.launch {
            settingsRepository.getDisableVibrations().collectLatest { MotionPreferences.disableVibrations = it }
        }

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
            // "Disable Animations" snaps the theme switch instead of gliding;
            // the identical-pick no-refresh rule below still applies.
            val themeFraction by animateFloatAsState(
                targetValue = if (isDarkTheme) 1f else 0f,
                animationSpec = if (MotionPreferences.animationsEnabled) {
                    tween(durationMillis = 420, easing = FastOutSlowInEasing)
                } else {
                    snap()
                },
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
                    // First-run setup (Task 4) gates the app once; the local
                    // app lock (Task 4.1) gates every cold start after that.
                    val onboardingComplete by settingsRepository.getOnboardingComplete()
                        .collectAsState(initial = true)
                    if (!onboardingComplete) {
                        OnboardingScreen(onFinish = { /* state flips the gate itself */ })
                    } else {
                        AppLockGate {
                            AppNavigation()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(powerSaveReceiver)
        super.onDestroy()
    }
}