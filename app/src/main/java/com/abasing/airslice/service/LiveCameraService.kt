package com.abasing.airslice.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.abasing.airslice.R
import com.abasing.airslice.data.camera.LiveCameraManager
import com.abasing.airslice.presentation.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service hosting the Live Camera stream while the user has it
 * started. The camera is bound to this service's lifecycle so capture
 * continues with the app in the background and the screen off; the
 * notification exposes a direct Stop action.
 *
 * All logic lives in [LiveCameraManager]; this service only owns the
 * foreground lifecycle and notification.
 */
@AndroidEntryPoint
class LiveCameraService : LifecycleService() {

    @Inject
    lateinit var liveCameraManager: LiveCameraManager

    override fun onBind(intent: Intent): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> startStreaming()
            ACTION_STOP -> stopStreaming()
        }
        return START_NOT_STICKY
    }

    private fun startStreaming() {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        lifecycleScope.launch {
            liveCameraManager.start(this@LiveCameraService)
            // Reflect client changes in the notification while running (stats
            // churn is filtered out so the notification stays quiet).
            lifecycleScope.launch {
                liveCameraManager.state
                    .map { it.phase to it.clientName }
                    .distinctUntilChanged()
                    .collect { (_, clientName) ->
                        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        manager.notify(NOTIFICATION_ID, buildNotification(clientName))
                    }
            }
            if (liveCameraManager.state.value.phase == com.abasing.airslice.data.camera.LiveCameraManager.Phase.ERROR) {
                stopSelf()
            }
        }
    }

    private fun stopStreaming() {
        liveCameraManager.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away stops the camera: streaming is explicitly
        // user-initiated and must not continue invisibly.
        liveCameraManager.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        liveCameraManager.stop()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.live_camera_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.live_camera_notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(clientName: String? = null): android.app.Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, LiveCameraService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = when {
            clientName != null -> getString(R.string.live_camera_notification_streaming, clientName)
            else -> getString(R.string.live_camera_notification_waiting)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_server_notification)
            .setContentTitle(getString(R.string.live_camera_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.live_camera_notification_stop), stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "LiveCameraService"
        const val ACTION_START = "com.abasing.airslice.action.START_LIVE_CAMERA"
        const val ACTION_STOP = "com.abasing.airslice.action.STOP_LIVE_CAMERA"
        const val CHANNEL_ID = "airslice_live_camera"
        const val NOTIFICATION_ID = 1005
    }
}
