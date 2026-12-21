package com.example.car

import android.graphics.Rect
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.ai.VoiceChatPhase
import com.example.ai.VoiceConversationManager
import com.example.data.AppSettings
import com.example.data.ClusterLayoutMode
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.MapTileCache
import com.example.data.RoutePoint
import com.example.data.SettingsRepository
import com.example.data.TripState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class CarHomeScreen(carContext: CarContext) : Screen(carContext) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val voiceManager = VoiceConversationManager.getInstance(carContext)

    @Volatile
    private var telemetry = DriveTelemetry()
    @Volatile
    private var settings = AppSettings()
    @Volatile
    private var latestAiMessage: CoPilotMessage? = null
    @Volatile
    private var voicePhase: VoiceChatPhase = VoiceChatPhase.IDLE
    @Volatile
    private var surfaceContainer: SurfaceContainer? = null
    @Volatile
    private var visibleArea: Rect? = null
    @Volatile
    private var isScreenVisible = false

    private val surfaceLock = Any()
    private var screenScope: CoroutineScope? = null
    private var renderJob: Job? = null
    private var displayedSpeed = 0f
    @Volatile
    private var mapZoomOffset = 0

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            synchronized(surfaceLock) {
                surfaceContainer = container
            }
            drawSingleFrame(pulsePhase = 0.5f)
        }

        override fun onVisibleAreaChanged(area: Rect) {
            visibleArea = if (!area.isEmpty) Rect(area) else null
            drawSingleFrame(pulsePhase = 0.5f)
        }

        override fun onStableAreaChanged(area: Rect) {
            if (visibleArea == null && !area.isEmpty) {
                visibleArea = Rect(area)
                drawSingleFrame(pulsePhase = 0.5f)
            }
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            synchronized(surfaceLock) {
                surfaceContainer = null
            }
        }
    }

    init {
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isScreenVisible = true
                telemetryRepo.startTracking()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    telemetryRepo.telemetry.collectLatest { telemetry = it }
                }
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { settings = it }
                }
                scope.launch {
                    telemetryRepo.latestAssistantMessage.collectLatest { latestAiMessage = it }
                }
                scope.launch {
                    voiceManager.state.collectLatest { vs ->
                        if (voicePhase != vs.phase) {
                            voicePhase = vs.phase
                            invalidate()
                        }
                    }
                }
                startRenderLoop(scope)
            }

            override fun onStop(owner: LifecycleOwner) {
                isScreenVisible = false
                renderJob?.cancel()
                renderJob = null
                screenScope?.cancel()
                screenScope = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                synchronized(surfaceLock) {
                    surfaceContainer = null
                }
                runCatching {
                    carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
                }
            }
        })
    }

    private fun startRenderLoop(scope: CoroutineScope) {
        renderJob?.cancel()
        renderJob = scope.launch(Dispatchers.Default) {
            var tick = 0
            while (isActive && isScreenVisible) {
                val snap = telemetry
                val cfg = settings
                val targetSpeed = snap.currentSpeedMps * cfg.speedUnit.factorFromMps.toFloat()
                val delta = targetSpeed - displayedSpeed
                displayedSpeed = if (abs(delta) < 0.15f) targetSpeed else displayedSpeed + delta * 0.24f

                val pulsePhase = ((tick % 24) / 24f)
                drawSingleFrame(pulsePhase)
                tick++

                val highRefresh = abs(delta) > 0.3f || snap.currentSpeedMps > 1.0f || snap.tripState == TripState.RUNNING
                if (cfg.clusterLayoutMode == ClusterLayoutMode.SPLIT_MAP && tick % 25 == 0) {
                    val pts = snap.activeRoutePoints.ifEmpty {
                        val lat = snap.latitude
                        val lng = snap.longitude
                        if (lat != null && lng != null) listOf(RoutePoint(lat, lng, snap.currentSpeedMps)) else emptyList()
                    }
                    if (pts.isNotEmpty()) {
                        val container = surfaceContainer
                        val mW = (container?.width ?: 960) * 0.58f
                        val mH = (container?.height ?: 520) * 0.62f
                        scope.launch(Dispatchers.IO) {
                            val base = MapTileCache.computeFitViewport(pts, mW, mH, paddingPx = 42f)
                            if (base != null) {
                                val adjustedZoom = (base.zoom + mapZoomOffset).coerceIn(10, 17)
                                val scaleRatio = if (adjustedZoom >= base.zoom) {
                                    (1 shl (adjustedZoom - base.zoom)).toDouble()
                                } else {
                                    1.0 / (1 shl (base.zoom - adjustedZoom)).toDouble()
                                }
                                val vp = base.copy(
                                    zoom = adjustedZoom,
                                    centerWorldX = base.centerWorldX * scaleRatio,
                                    centerWorldY = base.centerWorldY * scaleRatio
                                )
                                MapTileCache.preloadViewport(carContext, vp, mW, mH)
                            }
                        }
                    }
                }
                delay(if (highRefresh) 33L else 220L)
            }
        }
    }

    private fun drawSingleFrame(pulsePhase: Float) {
        synchronized(surfaceLock) {
            val container = surfaceContainer ?: return
            val surface = container.surface ?: return
            if (!surface.isValid) return
            val width = container.width
            val height = container.height
            if (width <= 0 || height <= 0) return

            val canvas = runCatching { surface.lockCanvas(null) }.getOrNull() ?: return
            try {
                WidescreenClusterRenderer.drawCluster(
                    context = carContext,
                    canvas = canvas,
                    fullWidth = width.toFloat(),
                    fullHeight = height.toFloat(),
                    safeArea = visibleArea,
                    telemetry = telemetry,
                    animatedSpeed = displayedSpeed,
                    style = settings.gaugeStyle,
                    unit = settings.speedUnit,
                    speedLimit = settings.speedLimitValue,
                    latestAiMessage = latestAiMessage,
                    pulsePhase = pulsePhase,
                    clusterTheme = settings.clusterTheme,
                    layoutMode = settings.clusterLayoutMode,
                    driveProfile = settings.driveProfile,
                    bestZeroToHundredMs = settings.bestZeroToHundredMs,
                    mapZoomOffset = mapZoomOffset
                )
            } catch (_: Throwable) {
                // Swallow unexpected Canvas/font errors during host surface teardown
            } finally {
                runCatching { surface.unlockCanvasAndPost(canvas) }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val isRecording = telemetry.tripState == TripState.RUNNING
        val recordIconRes = if (isRecording) R.drawable.ic_car_pause else R.drawable.ic_car_record

        // NavigationTemplate action strip: up to 4 icon-only pills floating cleanly in top corner
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_gauge)
                        ).build()
                    )
                    .setOnClickListener {
                        val nextStyle = settings.gaugeStyle.next()
                        settings = settings.copy(gaugeStyle = nextStyle)
                        screenScope?.launch {
                            settingsRepo.setGaugeStyle(nextStyle)
                        }
                        CarToast.makeText(
                            carContext,
                            "Kadran: ${nextStyle.displayName}",
                            CarToast.LENGTH_SHORT
                        ).show()
                        drawSingleFrame(0.5f)
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, recordIconRes)
                        ).build()
                    )
                    .setOnClickListener {
                        telemetryRepo.startOrToggleTrip()
                        val msg = if (telemetryRepo.telemetry.value.tripState == TripState.RUNNING) {
                            "Yol kaydı başladı"
                        } else {
                            "Yol kaydı duraklatıldı"
                        }
                        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                        invalidate()
                        drawSingleFrame(0.5f)
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_history)
                        ).build()
                    )
                    .setOnClickListener {
                        screenManager.push(CarTripHistoryScreen(carContext))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_menu)
                        ).build()
                    )
                    .setOnClickListener {
                        screenManager.push(CarMenuGridScreen(carContext))
                    }
                    .build()
            )
            .build()

        // Secondary MapActionStrip for instant voice chat, layout, theme, and zoom directly from the wheel
        val micIconBuilder = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_mic)
        )
        when (voicePhase) {
            VoiceChatPhase.LISTENING -> micIconBuilder.setTint(CarColor.RED)
            VoiceChatPhase.SPEAKING -> micIconBuilder.setTint(CarColor.GREEN)
            VoiceChatPhase.THINKING -> micIconBuilder.setTint(CarColor.YELLOW)
            else -> Unit
        }

        val mapActionStripBuilder = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(micIconBuilder.build())
                    .setOnClickListener {
                        if (!voiceManager.hasAudioPermission()) {
                            CarToast.makeText(
                                carContext,
                                "Mikrofon izni için telefonda Asistan → Konuş'a dokun",
                                CarToast.LENGTH_LONG
                            ).show()
                        } else {
                            val wasListening = voiceManager.state.value.phase == VoiceChatPhase.LISTENING
                            voiceManager.toggleListening()
                            CarToast.makeText(
                                carContext,
                                if (wasListening) "Dinleme durduruldu" else "Dinliyorum… Konuşabilirsin",
                                CarToast.LENGTH_SHORT
                            ).show()
                            invalidate()
                        }
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_dashboard)
                        ).build()
                    )
                    .setOnClickListener {
                        val nextLayout = settings.clusterLayoutMode.next()
                        settings = settings.copy(clusterLayoutMode = nextLayout)
                        screenScope?.launch { settingsRepo.setClusterLayoutMode(nextLayout) }
                        CarToast.makeText(carContext, "Düzen: ${nextLayout.displayName}", CarToast.LENGTH_SHORT).show()
                        invalidate()
                        drawSingleFrame(0.5f)
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_assistant)
                        ).build()
                    )
                    .setOnClickListener {
                        val nextTheme = settings.clusterTheme.next()
                        settings = settings.copy(clusterTheme = nextTheme)
                        screenScope?.launch { settingsRepo.setClusterTheme(nextTheme) }
                        CarToast.makeText(carContext, "Tema: ${nextTheme.displayName}", CarToast.LENGTH_SHORT).show()
                        drawSingleFrame(0.5f)
                    }
                    .build()
            )
        if (settings.clusterLayoutMode == ClusterLayoutMode.SPLIT_MAP) {
            mapActionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_saved)
                        ).build()
                    )
                    .setOnClickListener {
                        mapZoomOffset = when (mapZoomOffset) {
                            0 -> 1
                            1 -> 2
                            2 -> -1
                            else -> 0
                        }
                        CarToast.makeText(carContext, "Harita Yakınlık: ${if (mapZoomOffset >= 0) "+$mapZoomOffset" else "$mapZoomOffset"}", CarToast.LENGTH_SHORT).show()
                        drawSingleFrame(0.5f)
                    }
                    .build()
            )
        }

        // Pure free-drive full-screen NavigationTemplate — surface fills 100% of Android Auto screen!
        val navBuilder = NavigationTemplate.Builder()
            .setActionStrip(actionStrip)
        runCatching {
            navBuilder.setMapActionStrip(mapActionStripBuilder.build())
        }
        return navBuilder.build()
    }
}
