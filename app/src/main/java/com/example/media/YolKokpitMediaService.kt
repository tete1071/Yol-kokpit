package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R

/**
 * Foreground MediaSessionService so Live Radio & TV audio continues seamlessly
 * in the background, on the lock screen, and with steering wheel controls.
 *
 * Calls startForeground() immediately in onStartCommand() using the same notification
 * ID and channel as Media3's DefaultMediaNotificationProvider so Android 12–16 never
 * throws ForegroundServiceDidNotStartInTimeException while streams buffer.
 */
@OptIn(UnstableApi::class)
class YolKokpitMediaService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(MEDIA_NOTIFICATION_ID)
            .setChannelId(CHANNEL_ID)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_car_tv)
        setMediaNotificationProvider(notificationProvider)

        val manager = YolKokpitPlayerManager.getInstance(this)
        val player = manager.ensurePlayer()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        promoteToForegroundSafely()
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun promoteToForegroundSafely() {
        val manager = YolKokpitPlayerManager.getInstance(this)
        val currentName = manager.state.value.currentChannel?.name ?: "Canlı TV & Radyo"
        val notification = buildPlaceholderNotification(currentName)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    MEDIA_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(MEDIA_NOTIFICATION_ID, notification)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to promote media service to foreground", err)
        }
    }

    private fun buildPlaceholderNotification(title: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_car_tv)
            .setContentTitle(title)
            .setContentText("YolKokpit canlı yayın hazırlanıyor…")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Canlı TV & Radyo",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Arka plan TV ve radyo yayın kontrolleri"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "YolKokpitMediaService"
        private const val CHANNEL_ID = "yolkokpit_media_playback"
        private const val MEDIA_NOTIFICATION_ID = 2041
    }
}
