package com.example.car

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.SpeedUnit
import com.example.media.MediaChannelType
import com.example.media.MediaPlaybackState
import com.example.media.YolKokpitPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * Full-screen Android Auto Live TV & Radio player using Car App Library Surface.
 * - Live TV video plays directly on the head-unit Surface when parked/stopped (< 8 km/h).
 * - While moving (>= 8 km/h), video pauses automatically for driving safety while audio
 *   continues cleanly and a high-contrast safety/audio card renders on the screen.
 */
class CarLiveMediaPlayerScreen(carContext: CarContext) : Screen(carContext) {

    private val playerManager = YolKokpitPlayerManager.getInstance(carContext)
    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)

    @Volatile
    private var playback = MediaPlaybackState()
    @Volatile
    private var telemetry = DriveTelemetry()
    @Volatile
    private var speedUnit = SpeedUnit.KMH
    @Volatile
    private var surfaceContainer: SurfaceContainer? = null
    @Volatile
    private var visibleArea: Rect? = null
    @Volatile
    private var isScreenVisible = false
    @Volatile
    private var isVideoAttached = false

    private val surfaceLock = Any()
    private var screenScope: CoroutineScope? = null
    private var renderJob: Job? = null

    private val ownerId = "car_live_media_surface"

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            synchronized(surfaceLock) {
                surfaceContainer = container
            }
            syncSurfaceOrDraw(0f)
        }

        override fun onVisibleAreaChanged(area: Rect) {
            visibleArea = if (!area.isEmpty) Rect(area) else null
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            synchronized(surfaceLock) {
                surfaceContainer = null
            }
            detachVideoIfNeeded()
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isScreenVisible = true
                runCatching {
                    carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
                }
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    playerManager.state.collectLatest { st ->
                        val changed = playback.isPlaying != st.isPlaying ||
                            playback.currentChannel?.id != st.currentChannel?.id ||
                            playback.audioOnlyOverride != st.audioOnlyOverride
                        playback = st
                        if (changed) {
                            invalidate()
                            syncSurfaceOrDraw(0.5f)
                        }
                    }
                }
                scope.launch {
                    telemetryRepo.telemetry.collectLatest { t ->
                        telemetry = t
                    }
                }
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { s ->
                        speedUnit = s.speedUnit
                    }
                }
                startRenderLoop(scope)
            }

            override fun onStop(owner: LifecycleOwner) {
                isScreenVisible = false
                renderJob?.cancel()
                renderJob = null
                detachVideoIfNeeded()
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    private fun isDrivingMotionLocked(): Boolean {
        return telemetry.currentSpeedMps >= SAFETY_VIDEO_LOCK_SPEED_MPS
    }

    private fun shouldShowVideoOnSurface(): Boolean {
        val ch = playback.currentChannel ?: return false
        return ch.type == MediaChannelType.TV &&
            !playback.audioOnlyOverride &&
            !isDrivingMotionLocked() &&
            playback.errorMessage == null
    }

    private fun detachVideoIfNeeded() {
        if (isVideoAttached) {
            isVideoAttached = false
            playerManager.detachVideoSurface(ownerId)
        }
    }

    private fun startRenderLoop(scope: CoroutineScope) {
        renderJob?.cancel()
        renderJob = scope.launch(Dispatchers.Main.immediate) {
            var tick = 0
            while (isActive && isScreenVisible) {
                syncSurfaceOrDraw((tick % 40) / 40f)
                tick++
                delay(if (shouldShowVideoOnSurface()) 500L else 120L)
            }
        }
    }

    private fun syncSurfaceOrDraw(phase: Float) {
        val container = synchronized(surfaceLock) { surfaceContainer } ?: return
        val surface = container.surface ?: return
        if (!surface.isValid) return

        if (shouldShowVideoOnSurface()) {
            if (!isVideoAttached) {
                isVideoAttached = true
                playerManager.attachVideoSurface(ownerId, surface)
            }
            return
        }

        // Audio mode (Radio, manual Audio-Only, Error, or Driving Safety Lock)
        detachVideoIfNeeded()
        drawAudioCard(surface, container.width.toFloat(), container.height.toFloat(), phase)
    }

    private fun drawAudioCard(surface: android.view.Surface, w: Float, h: Float, phase: Float) {
        if (w <= 0f || h <= 0f) return
        val canvas: Canvas = runCatching { surface.lockCanvas(null) }.getOrNull() ?: return
        try {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(Color.parseColor("#070B14"), Color.parseColor("#111D30"), Color.parseColor("#070B14")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, bgPaint)

            val ch = playback.currentChannel
            val drivingLocked = ch?.type == MediaChannelType.TV && isDrivingMotionLocked() && !playback.audioOnlyOverride
            val cx = w * 0.5f
            val cy = h * 0.46f

            // Pulsing accent halo
            val haloColor = when {
                drivingLocked -> Color.parseColor("#FFB020")
                playback.errorMessage != null -> Color.parseColor("#FF4D5E")
                else -> Color.parseColor("#00D4FF")
            }
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(44, Color.red(haloColor), Color.green(haloColor), Color.blue(haloColor))
            }
            canvas.drawCircle(cx, cy - h * 0.08f, minOf(w, h) * 0.25f, haloPaint)

            // Badge text
            val badgeLabel = when {
                ch == null -> "KANAL SEÇİN"
                drivingLocked -> "SÜRÜŞ GÜVENLİĞİ · SES MODU"
                playback.errorMessage != null -> "BAĞLANTI HATASI"
                playback.isBuffering -> "YÜKLENİYOR..."
                ch.type == MediaChannelType.TV -> "CANLI TV · SES MODU"
                else -> "● CANLI RADYO"
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (h * 0.045f).coerceIn(14f, 26f)
                textAlign = Paint.Align.CENTER
                color = haloColor
            }
            canvas.drawText(badgeLabel, cx, cy - h * 0.14f, badgePaint)

            // Channel Name
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (h * 0.115f).coerceIn(28f, 68f)
                textAlign = Paint.Align.CENTER
                color = Color.WHITE
            }
            canvas.drawText(ch?.name ?: "YolKokpit Medya", cx, cy, titlePaint)

            // Subtitle
            val subtitle = when {
                playback.errorMessage != null -> playback.errorMessage.orEmpty()
                drivingLocked -> "Hareket halindeyken video kapalı, ses devam ediyor. Durduğunuzda görüntü otomatik açılır."
                ch != null -> ch.groupTitle.ifBlank { ch.type.labelTr }
                else -> "Canlı TV veya radyo seçmek için menüye dönün."
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = (h * 0.042f).coerceIn(14f, 24f)
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#B0C0D4")
            }
            canvas.drawText(subtitle, cx, cy + h * 0.09f, subPaint)

            // Equalizer bars
            if (playback.isPlaying && playback.errorMessage == null) {
                val barCount = 14
                val barW = (w * 0.014f).coerceIn(6f, 14f)
                val gap = barW * 0.9f
                val totalW = barCount * barW + (barCount - 1) * gap
                val startX = cx - totalW / 2f
                val baseY = h * 0.78f
                val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = haloColor }
                for (i in 0 until barCount) {
                    val amp = ((sin((phase * Math.PI * 2) + i * 0.65) + 1.0) * 0.5).toFloat()
                    val barH = (h * 0.03f) + amp * (h * 0.10f)
                    val x = startX + i * (barW + gap)
                    canvas.drawRoundRect(RectF(x, baseY - barH, x + barW, baseY), 6f, 6f, eqPaint)
                }
            }

            // Live speed pill at bottom
            val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, speedUnit)
            val speedPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (h * 0.048f).coerceIn(15f, 26f)
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#DCE6F2")
            }
            canvas.drawText("$speedInt ${speedUnit.label}", cx, h * 0.90f, speedPillPaint)
        } catch (_: Throwable) {
            // Swallow transient teardown canvas errors
        } finally {
            runCatching { surface.unlockCanvasAndPost(canvas) }
        }
    }

    override fun onGetTemplate(): Template {
        val playPauseRes = if (playback.isPlaying) R.drawable.ic_car_pause else R.drawable.ic_car_play

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_prev)).build())
                    .setOnClickListener {
                        playerManager.playPrevious()
                        invalidate()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, playPauseRes)).build())
                    .setOnClickListener {
                        playerManager.togglePlayPause()
                        invalidate()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_next)).build())
                    .setOnClickListener {
                        playerManager.playNext()
                        invalidate()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Geri")
                    .setOnClickListener {
                        screenManager.pop()
                    }
                    .build()
            )
            .build()

        val mapStripBuilder = ActionStrip.Builder()
        if (playback.currentChannel?.type == MediaChannelType.TV) {
            mapStripBuilder.addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(
                                carContext,
                                if (playback.audioOnlyOverride) R.drawable.ic_car_tv else R.drawable.ic_car_radio
                            )
                        ).build()
                    )
                    .setOnClickListener {
                        val next = !playback.audioOnlyOverride
                        playerManager.setAudioOnlyOverride(next)
                        CarToast.makeText(
                            carContext,
                            if (next) "Ses Modu Aktif" else "Video Modu (Park Halinde)",
                            CarToast.LENGTH_SHORT
                        ).show()
                        invalidate()
                        syncSurfaceOrDraw(0.5f)
                    }
                    .build()
            )
        }

        val navBuilder = NavigationTemplate.Builder()
            .setActionStrip(actionStrip)
        if (playback.currentChannel?.type == MediaChannelType.TV) {
            runCatching { navBuilder.setMapActionStrip(mapStripBuilder.build()) }
        }
        return navBuilder.build()
    }

    companion object {
        private const val SAFETY_VIDEO_LOCK_SPEED_MPS = 2.22f // ~8 km/h
    }
}
