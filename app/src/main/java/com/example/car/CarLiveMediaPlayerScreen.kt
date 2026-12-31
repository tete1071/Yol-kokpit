package com.example.car

import android.app.Presentation
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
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
 * Full-screen Android Auto Live TV & Radio player using the official
 * Car App Library VirtualDisplay + Presentation pattern with Media3 PlayerView (TextureView).
 *
 * Using VirtualDisplay + TextureView eliminates BufferQueue conflicts between Canvas and
 * MediaCodec, preserves 16:9 TV aspect ratio on ultrawide car displays, and switches smoothly
 * between video (when parked < 8 km/h) and high-contrast audio mode (while moving >= 8 km/h).
 */
@OptIn(UnstableApi::class)
class CarLiveMediaPlayerScreen(carContext: CarContext) : Screen(carContext) {

    private val playerManager = YolKokpitPlayerManager.getInstance(carContext)
    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)

    @Volatile
    private var playback = playerManager.state.value
    @Volatile
    private var telemetry = telemetryRepo.telemetry.value
    @Volatile
    private var speedUnit = SpeedUnit.KMH
    @Volatile
    private var visibleArea: Rect? = null
    @Volatile
    private var surfaceHeight: Int = 0
    @Volatile
    private var isScreenVisible = false

    private var lastTemplateIsPlaying: Boolean? = null
    private var lastTemplateChannelType: MediaChannelType? = null
    private var lastTemplateAudioOnly: Boolean? = null

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var playerView: PlayerView? = null
    private var audioOverlay: View? = null
    private var bufferingView: View? = null
    private var badgeText: TextView? = null
    private var titleText: TextView? = null
    private var subtitleText: TextView? = null
    private var hudContainer: View? = null
    private var hudChannelText: TextView? = null
    private var hudSpeedText: TextView? = null
    private var equalizerView: EqualizerBarsView? = null

    private var screenScope: CoroutineScope? = null
    private var eqJob: Job? = null

    private val ownerId = "car_live_media_presentation"

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            createOrUpdatePresentation(container)
        }

        override fun onVisibleAreaChanged(area: Rect) {
            visibleArea = if (!area.isEmpty) Rect(area) else null
            applyVisibleAreaPadding()
        }

        override fun onStableAreaChanged(area: Rect) {
            if (visibleArea == null && !area.isEmpty) {
                visibleArea = Rect(area)
                applyVisibleAreaPadding()
            }
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            releasePresentation()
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
                        playback = st
                        updatePresentationUi()
                        maybeInvalidateTemplate(st)
                    }
                }
                scope.launch {
                    telemetryRepo.telemetry.collectLatest { t ->
                        telemetry = t
                        updatePresentationUi()
                    }
                }
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { s ->
                        speedUnit = s.speedUnit
                        updatePresentationUi()
                    }
                }
                startEqualizerLoop(scope)
            }

            override fun onStop(owner: LifecycleOwner) {
                isScreenVisible = false
                eqJob?.cancel()
                eqJob = null
                releasePresentation()
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    private fun maybeInvalidateTemplate(st: MediaPlaybackState) {
        val type = st.currentChannel?.type
        if (lastTemplateIsPlaying != st.isPlaying ||
            lastTemplateChannelType != type ||
            lastTemplateAudioOnly != st.audioOnlyOverride
        ) {
            lastTemplateIsPlaying = st.isPlaying
            lastTemplateChannelType = type
            lastTemplateAudioOnly = st.audioOnlyOverride
            invalidate()
        }
    }

    private fun createOrUpdatePresentation(container: SurfaceContainer) {
        val surface = container.surface ?: return
        if (!surface.isValid) return
        val w = container.width
        val h = container.height
        if (w <= 0 || h <= 0) return
        val dpi = container.dpi.coerceAtLeast(120)
        surfaceHeight = h

        releasePresentation()

        runCatching {
            val dm = carContext.getSystemService(DisplayManager::class.java)
            val vd = dm.createVirtualDisplay(
                "YolKokpitLiveMedia",
                w,
                h,
                dpi,
                surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            ) ?: return

            val pres = Presentation(carContext, vd.display)
            val root = LayoutInflater.from(carContext).inflate(R.layout.car_live_media_player, null)
            val pv = root.findViewById<PlayerView>(R.id.car_media_player_view)
            val overlay = root.findViewById<View>(R.id.car_media_audio_overlay)
            val buffering = root.findViewById<View>(R.id.car_media_buffering)
            val badge = root.findViewById<TextView>(R.id.car_media_badge)
            val title = root.findViewById<TextView>(R.id.car_media_title)
            val sub = root.findViewById<TextView>(R.id.car_media_subtitle)
            val eqContainer = root.findViewById<FrameLayout>(R.id.car_media_eq_container)
            val hud = root.findViewById<LinearLayout>(R.id.car_media_hud_container)
            val hudCh = root.findViewById<TextView>(R.id.car_media_hud_channel)
            val hudSpd = root.findViewById<TextView>(R.id.car_media_hud_speed)

            overlay.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#070B14"),
                    Color.parseColor("#112036"),
                    Color.parseColor("#070B14")
                )
            )
            val eq = EqualizerBarsView(carContext)
            eqContainer.addView(
                eq,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            pres.setContentView(root)
            pres.show()

            virtualDisplay = vd
            presentation = pres
            playerView = pv
            audioOverlay = overlay
            bufferingView = buffering
            badgeText = badge
            titleText = title
            subtitleText = sub
            hudContainer = hud
            hudChannelText = hudCh
            hudSpeedText = hudSpd
            equalizerView = eq

            playerManager.attachPlayerView(ownerId, pv)
            applyVisibleAreaPadding()
            updatePresentationUi()
        }.onFailure { err ->
            Log.e(TAG, "Failed to create Android Auto media Presentation", err)
            releasePresentation()
        }
    }

    private fun releasePresentation() {
        playerView?.let { pv ->
            playerManager.detachPlayerView(ownerId, pv)
        }
        playerView = null
        audioOverlay = null
        bufferingView = null
        badgeText = null
        titleText = null
        subtitleText = null
        hudContainer = null
        hudChannelText = null
        hudSpeedText = null
        equalizerView = null

        runCatching { presentation?.dismiss() }
        presentation = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
    }

    private fun applyVisibleAreaPadding() {
        val hud = hudContainer ?: return
        val area = visibleArea
        val fullH = surfaceHeight
        val bottomPad = if (area != null && fullH > 0) {
            (fullH - area.bottom).coerceAtLeast(12) + 12
        } else {
            16
        }
        val sidePad = if (area != null) area.left.coerceAtLeast(16) + 10 else 20
        hud.setPadding(sidePad, 0, sidePad, bottomPad)
    }

    private fun isDrivingMotionLocked(): Boolean {
        return telemetry.currentSpeedMps >= SAFETY_VIDEO_LOCK_SPEED_MPS
    }

    private fun startEqualizerLoop(scope: CoroutineScope) {
        eqJob?.cancel()
        eqJob = scope.launch(Dispatchers.Main.immediate) {
            var tick = 0
            while (isActive && isScreenVisible) {
                val eq = equalizerView
                if (eq != null && audioOverlay?.visibility == View.VISIBLE && playback.isPlaying && playback.errorMessage == null) {
                    eq.setPhase((tick % 40) / 40f, true)
                }
                tick++
                delay(120L)
            }
        }
    }

    private fun updatePresentationUi() {
        val ch = playback.currentChannel
        val overlay = audioOverlay ?: return
        val buffering = bufferingView ?: return
        val drivingLocked = ch?.type == MediaChannelType.TV &&
            isDrivingMotionLocked() &&
            !playback.audioOnlyOverride
        val showVideo = ch != null &&
            ch.type == MediaChannelType.TV &&
            !playback.audioOnlyOverride &&
            !drivingLocked &&
            playback.errorMessage == null

        overlay.visibility = if (showVideo) View.GONE else View.VISIBLE
        buffering.visibility = if (playback.isBuffering && playback.errorMessage == null) {
            View.VISIBLE
        } else {
            View.GONE
        }

        val accentColor = when {
            drivingLocked -> Color.parseColor("#FFB020")
            playback.errorMessage != null -> Color.parseColor("#FF4D5E")
            else -> Color.parseColor("#00D4FF")
        }

        badgeText?.apply {
            setTextColor(accentColor)
            text = when {
                ch == null -> "KANAL SEÇİN"
                drivingLocked -> "SÜRÜŞ GÜVENLİĞİ · SES MODU"
                playback.errorMessage != null -> "YAYIN HATASI"
                playback.isBuffering -> "YÜKLENİYOR…"
                ch.type == MediaChannelType.TV -> "CANLI TV · SES MODU"
                else -> "● CANLI RADYO"
            }
        }
        titleText?.text = ch?.name ?: "YolKokpit Medya"
        subtitleText?.text = when {
            playback.errorMessage != null -> playback.errorMessage.orEmpty()
            drivingLocked -> "Hareket halindeyken video kapalı, ses devam ediyor. Durduğunuzda görüntü otomatik açılır."
            ch != null -> ch.groupTitle.ifBlank { ch.type.labelTr }
            else -> "Canlı TV veya radyo seçmek için menüye dönün."
        }

        equalizerView?.apply {
            setColor(accentColor)
            setPhase(0.2f, playback.isPlaying && playback.errorMessage == null)
        }

        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, speedUnit)
        hudChannelText?.apply {
            text = if (ch != null) {
                val dot = if (playback.isPlaying && playback.errorMessage == null) "● " else ""
                "$dot${ch.name}"
            } else {
                "YolKokpit Medya"
            }
            visibility = if (showVideo) View.VISIBLE else View.GONE
        }
        hudSpeedText?.text = "$speedInt ${speedUnit.label}"
    }

    override fun onGetTemplate(): Template {
        val playPauseRes = if (playback.isPlaying) R.drawable.ic_car_pause else R.drawable.ic_car_play
        lastTemplateIsPlaying = playback.isPlaying
        lastTemplateChannelType = playback.currentChannel?.type
        lastTemplateAudioOnly = playback.audioOnlyOverride

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_prev)).build())
                    .setOnClickListener { playerManager.playPrevious() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, playPauseRes)).build())
                    .setOnClickListener { playerManager.togglePlayPause() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_next)).build())
                    .setOnClickListener { playerManager.playNext() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Geri")
                    .setOnClickListener { screenManager.pop() }
                    .build()
            )
            .build()

        val navBuilder = NavigationTemplate.Builder()
            .setActionStrip(actionStrip)

        if (playback.currentChannel?.type == MediaChannelType.TV) {
            val mapStrip = ActionStrip.Builder()
                .addAction(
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
                        }
                        .build()
                )
                .build()
            runCatching { navBuilder.setMapActionStrip(mapStrip) }
        }

        return navBuilder.build()
    }

    private class EqualizerBarsView(context: Context) : View(context) {
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00D4FF")
        }
        private var phase = 0f
        private var active = false

        fun setColor(color: Int) {
            barPaint.color = color
        }

        fun setPhase(newPhase: Float, isActive: Boolean) {
            phase = newPhase
            active = isActive
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val barCount = 14
            val gap = w * 0.025f
            val barW = ((w - gap * (barCount - 1)) / barCount).coerceAtLeast(4f)
            val rect = RectF()
            for (i in 0 until barCount) {
                val amp = if (active) {
                    ((sin((phase * Math.PI * 2.0) + i * 0.65) + 1.0) * 0.5).toFloat()
                } else {
                    0.18f
                }
                val barH = (h * 0.22f) + amp * (h * 0.72f)
                val x = i * (barW + gap)
                rect.set(x, h - barH, x + barW, h)
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)
            }
        }
    }

    companion object {
        private const val TAG = "CarLiveMediaPlayer"
        private const val SAFETY_VIDEO_LOCK_SPEED_MPS = 2.22f // ~8 km/h
    }
}
