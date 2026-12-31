package com.myjarvis.assistant.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.myjarvis.assistant.MainActivity
import com.myjarvis.assistant.R
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.SafeLogger
import com.myjarvis.assistant.core.ServiceLocator

/**
 * Foreground service with microphone type (Android 14+ compliant).
 * Started strictly from a user-initiated action (button tap, floating pill, or QS tile).
 */
class VoiceForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AppConstants.ACTION_STOP_VOICE -> {
                ServiceLocator.assistantController.stopSession()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            AppConstants.ACTION_KILL_ALL -> {
                ServiceLocator.assistantController.killAll()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    AppConstants.VOICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(AppConstants.VOICE_NOTIFICATION_ID, notification)
            }
            acquireSafeWakeLock()
        } catch (t: Throwable) {
            SafeLogger.e("VoiceFGS", "Failed to enter foreground: ${t.javaClass.simpleName}")
            ServiceLocator.assistantController.stopSession()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireSafeWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyJarvis:VoiceSession").apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L) // Safe 15-minute ceiling
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            AppConstants.VOICE_NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_voice),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_voice_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceForegroundService::class.java).apply {
                action = AppConstants.ACTION_STOP_VOICE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val killIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, VoiceForegroundService::class.java).apply {
                action = AppConstants.ACTION_KILL_ALL
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val name = ServiceLocator.settingsRepository.current.assistantName
        return NotificationCompat.Builder(this, AppConstants.VOICE_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_notification)
            .setContentTitle("$name Voice Active")
            .setContentText("Microphone streaming only while you keep this session open.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop", stopIntent)
            .addAction(0, "Kill", killIntent)
            .build()
    }
}
