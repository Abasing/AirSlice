package com.abasing.airslice.presentation.ui.theme

import android.os.PowerManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Runtime gate for the two motion preferences (Settings: Disable Animations,
 * Disable Vibrations) and the Battery Saver reduction. Both preferences
 * default to OFF — motion and haptics are on until the user switches them
 * off, and Battery Saver only reduces nonessential feedback while active
 * without ever touching the stored preferences.
 */
object MotionPreferences {

    @Volatile
    var disableAnimations: Boolean = false

    @Volatile
    var disableVibrations: Boolean = false

    /** Set from PowerManager.isPowerSaveMode while the app is alive. */
    @Volatile
    var batterySaverActive: Boolean = false

    val animationsEnabled: Boolean
        get() = !disableAnimations && !batterySaverActive

    val hapticsEnabled: Boolean
        get() = !disableVibrations && !batterySaverActive
}

/**
 * One haptic entry point so meaningful interactions share consistent feedback
 * and every call site respects the Disable Vibrations preference. It uses
 * View.performHapticFeedback without the ignore-global-settings flag, so the
 * device's own haptic strength/system toggles keep applying on top.
 */
object Haptics {

    /** Light tick for button presses, filter chips, selection changes. */
    fun tap(view: View?) {
        if (view == null || !MotionPreferences.hapticsEnabled) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Distinct confirmation for successful copy, pairing, server start/stop. */
    fun confirm(view: View?) {
        if (view == null || !MotionPreferences.hapticsEnabled) return
        val constant = if (android.os.Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.CONFIRM
        } else {
            @Suppress("DEPRECATION")
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    /** Rejection / error emphasis (denied approval, invalid PIN). */
    fun reject(view: View?) {
        if (view == null || !MotionPreferences.hapticsEnabled) return
        val constant = if (android.os.Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.REJECT
        } else {
            @Suppress("DEPRECATION")
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }
}
