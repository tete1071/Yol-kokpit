package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppSettings
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.TripState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Location foreground service that keeps GPS trip recording alive reliably even when the user
 * connects to Android Auto without opening YolKokpit on the car screen or phone.
 */
class TripRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationUpdateJob: Job? = null
    private lateinit var telemetryRepo: DriveTelemetryRepository
    private lateinit var settingsRepo: SettingsRepository

    override fun onCreate() {
        super.onCreate()
        telemetryRepo = DriveTelemetryRepository.getInstance(applicationContext)
        settingsRepo = SettingsRepository.getInstance(applicationContext)
        ensureNotificationChannels(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_RECORDING

        when (action) {
            ACTION_STOP_SERVICE -> {
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                if (!enterForegroundSafely(buildRecordingNotification(telemetryRepo.telemetry.value, AppSettings()))) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                telemetryRepo.startOrToggleTrip()
                refreshNotificationNow()
                return START_STICKY
            }
            ACTION_FINISH_AND_SAVE -> {
                serviceScope.launch {
                    val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
                    val snap = telemetryRepo.telemetry.value
                    val distText = NavigationHelper.formatDistance(snap.distanceMeters, settings.speedUnit)
                    val durText = NavigationHelper.formatDurationMinutesTr(snap.elapsedSeconds)
                    val savedId = telemetryRepo.finishAndSaveTrip(settings.gaugeStyle, customTitle = null)
                    if (savedId != null) {
                        postAutoSavedNotification(applicationContext, "Yolculuk kaydedildi: $distText · $durText")
                    }
                    stopForegroundSafely()
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_START_RECORDING, ACTION_ENSURE_MONITORING -> {
                val initialNotification = buildRecordingNotification(telemetryRepo.telemetry.value, AppSettings())
                if (!enterForegroundSafely(initialNotification)) {
                    // Missing location permission or OS denied background FGS start
                    postConnectPromptNotification(applicationContext)
                    stopSelf()
                    return START_NOT_STICKY
                }
                telemetryRepo.startCarConnectionObserver()
                telemetryRepo.startTracking()
                if (action == ACTION_START_RECORDING) {
                    telemetryRepo.startAutoRecordingIfIdle()
                }
                startNotificationTicker()
                return START_STICKY
            }
            else -> {
                val initialNotification = buildRecordingNotification(telemetryRepo.telemetry.value, AppSettings())
                if (!enterForegroundSafely(initialNotification)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startNotificationTicker()
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        notificationUpdateJob?.cancel()
        notificationUpdateJob = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun enterForegroundSafely(notification: Notification): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID_RECORDING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID_RECORDING, notification)
            }
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot start location foreground service (permission denied): ${e.message}")
            false
        } catch (e: Exception) {
            Log.w(TAG, "Cannot start location foreground service: ${e.message}")
            false
        }
    }

    private fun stopForegroundSafely() {
        notificationUpdateJob?.cancel()
        notificationUpdateJob = null
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun startNotificationTicker() {
        if (notificationUpdateJob?.isActive == true) return
        notificationUpdateJob = serviceScope.launch {
            while (isActive) {
                val snap = telemetryRepo.telemetry.value
                val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
                if (snap.tripState == TripState.IDLE &&
                    snap.carConnectionStatus == com.example.data.CarConnectionStatus.NOT_CONNECTED
                ) {
                    stopForegroundSafely()
                    stopSelf()
                    break
                }
                updateRecordingNotification(snap, settings)
                delay(NOTIFICATION_UPDATE_INTERVAL_MS)
            }
        }
    }

    private fun refreshNotificationNow() {
        serviceScope.launch {
            val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
            updateRecordingNotification(telemetryRepo.telemetry.value, settings)
        }
    }

    private fun updateRecordingNotification(telemetry: DriveTelemetry, settings: AppSettings) {
        if (!hasNotificationPermission(applicationContext)) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID_RECORDING, buildRecordingNotification(telemetry, settings))
        }
    }

    private fun buildRecordingNotification(telemetry: DriveTelemetry, settings: AppSettings): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, TripRecordingService::class.java).apply {
            action = ACTION_TOGGLE_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            REQ_TOGGLE_PAUSE,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val finishIntent = Intent(this, TripRecordingService::class.java).apply {
            action = ACTION_FINISH_AND_SAVE
        }
        val finishPending = PendingIntent.getService(
            this,
            REQ_FINISH_SAVE,
            finishIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val distance = NavigationHelper.formatDistance(telemetry.distanceMeters, settings.speedUnit)
        val duration = NavigationHelper.formatDuration(telemetry.elapsedSeconds)
        val speed = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, settings.speedUnit)
        val unitLabel = if (settings.speedUnit == com.example.data.SpeedUnit.KMH) "km/s" else "mph"

        val title = when (telemetry.tripState) {
            TripState.RUNNING -> getString(R.string.notif_recording_title_running)
            TripState.PAUSED -> getString(R.string.notif_recording_title_paused)
            TripState.IDLE -> getString(R.string.notif_recording_title_ready)
        }
        val content = "$distance · $duration · $speed $unitLabel"
        val toggleLabel = if (telemetry.tripState == TripState.RUNNING) {
            getString(R.string.trip_pause)
        } else {
            getString(R.string.trip_resume)
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_car_record)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, toggleLabel, togglePending)

        if (telemetry.elapsedSeconds > 0L || telemetry.distanceMeters >= 1.0 || telemetry.activeRoutePoints.isNotEmpty()) {
            builder.addAction(0, getString(R.string.notif_action_finish_save), finishPending)
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "TripRecordingService"
        const val CHANNEL_RECORDING = "yolkokpit_trip_recording"
        const val CHANNEL_EVENTS = "yolkokpit_trip_events"

        const val NOTIFICATION_ID_RECORDING = 4101
        private const val NOTIFICATION_ID_SAVED = 4102
        private const val NOTIFICATION_ID_CONNECT_PROMPT = 4103

        const val ACTION_START_RECORDING = "com.example.action.START_RECORDING"
        const val ACTION_ENSURE_MONITORING = "com.example.action.ENSURE_MONITORING"
        const val ACTION_TOGGLE_PAUSE = "com.example.action.TOGGLE_PAUSE"
        const val ACTION_FINISH_AND_SAVE = "com.example.action.FINISH_AND_SAVE"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        private const val REQ_OPEN_APP = 100
        private const val REQ_TOGGLE_PAUSE = 101
        private const val REQ_FINISH_SAVE = 102
        private const val REQ_SAVED_OPEN = 103
        private const val REQ_PROMPT_OPEN = 104
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 3_000L

        fun hasForegroundLocationPermission(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        fun hasBackgroundLocationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                hasForegroundLocationPermission(context)
            }
        }

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val recordingChannel = NotificationChannel(
                CHANNEL_RECORDING,
                context.getString(R.string.notif_channel_recording_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_recording_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val eventsChannel = NotificationChannel(
                CHANNEL_EVENTS,
                context.getString(R.string.notif_channel_events_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_events_desc)
            }
            manager.createNotificationChannel(recordingChannel)
            manager.createNotificationChannel(eventsChannel)
        }

        /**
         * Attempts to start the location foreground service. Returns false if the OS blocked
         * starting it from background (for example when ACCESS_BACKGROUND_LOCATION is missing).
         */
        fun startServiceSafely(context: Context, action: String = ACTION_START_RECORDING): Boolean {
            if (!hasForegroundLocationPermission(context)) {
                return false
            }
            ensureNotificationChannels(context)
            val intent = Intent(context, TripRecordingService::class.java).apply {
                this.action = action
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "startForegroundService failed ($action): ${e.message}")
                false
            }
        }

        fun stopServiceSafely(context: Context) {
            runCatching {
                val intent = Intent(context, TripRecordingService::class.java)
                context.stopService(intent)
            }
        }

        fun postAutoSavedNotification(context: Context, summary: String) {
            if (!hasNotificationPermission(context)) return
            ensureNotificationChannels(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQ_SAVED_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_EVENTS)
                .setSmallIcon(R.drawable.ic_car_record)
                .setContentTitle(context.getString(R.string.notif_auto_saved_title))
                .setContentText(summary)
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            runCatching { manager.notify(NOTIFICATION_ID_SAVED, notif) }
        }

        fun postConnectPromptNotification(context: Context) {
            if (!hasNotificationPermission(context)) return
            ensureNotificationChannels(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_AUTO_START_FROM_NOTIFICATION, true)
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQ_PROMPT_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_EVENTS)
                .setSmallIcon(R.drawable.ic_car_record)
                .setContentTitle(context.getString(R.string.notif_connect_prompt_title))
                .setContentText(context.getString(R.string.notif_connect_prompt_desc))
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            runCatching { manager.notify(NOTIFICATION_ID_CONNECT_PROMPT, notif) }
        }

        const val EXTRA_AUTO_START_FROM_NOTIFICATION = "extra_auto_start_from_notification"
    }
}
