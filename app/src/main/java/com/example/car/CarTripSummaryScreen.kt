package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.data.AppSettings
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.TripState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CarTripSummaryScreen(carContext: CarContext) : Screen(carContext) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)

    private var telemetry = DriveTelemetry()
    private var settings = AppSettings()
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                telemetryRepo.startTracking()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    telemetryRepo.telemetry.collectLatest { telemetry = it }
                }
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { settings = it }
                }
                // Safe periodic refresh honoring Android Auto template discipline
                scope.launch {
                    while (isActive) {
                        invalidate()
                        val pts = telemetry.activeRoutePoints
                        if (pts.isNotEmpty() && carContext.carAppApiLevel >= 4) {
                            scope.launch {
                                val vp = com.example.data.MapTileCache.computeFitViewport(
                                    points = pts,
                                    widthPx = 592f,
                                    heightPx = 314f,
                                    paddingPx = 36f
                                )
                                if (vp != null && com.example.data.MapTileCache.preloadViewport(carContext, vp, 592f, 314f)) {
                                    invalidate()
                                }
                            }
                        }
                        delay(2500L)
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        val unit = settings.speedUnit
        val currentSpeed = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val avgSpeed = NavigationHelper.formatSpeedDecimal(telemetry.averageSpeedMps, unit)
        val maxSpeed = "${NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit)} ${unit.label}"
        val distance = NavigationHelper.formatDistance(telemetry.distanceMeters, unit)
        val duration = NavigationHelper.formatDuration(telemetry.elapsedSeconds)

        val toggleLabel = when (telemetry.tripState) {
            TripState.RUNNING -> carContext.getString(R.string.car_action_pause)
            TripState.PAUSED -> "Devam"
            TripState.IDLE -> carContext.getString(R.string.car_action_start)
        }

        val hasDataToSave = telemetry.elapsedSeconds > 0L || telemetry.distanceMeters >= 1.0 || telemetry.activeRoutePoints.isNotEmpty()

        val isLive = telemetry.tripState == TripState.RUNNING
        val speedBadge = CarIcon.Builder(
            IconCompat.createWithBitmap(
                GaugeBitmapRenderer.renderRowIconBadge(
                    carContext,
                    R.drawable.ic_car_dashboard,
                    if (isLive) "#FF4D5E" else "#2EE59D"
                )
            )
        ).build()
        val routeBadge = CarIcon.Builder(
            IconCompat.createWithBitmap(
                GaugeBitmapRenderer.renderRowIconBadge(
                    carContext,
                    R.drawable.ic_car_gauge,
                    "#FFD026"
                )
            )
        ).build()

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("$currentSpeed ${unit.label} · $distance")
                    .addText("Süre: $duration · Ort: $avgSpeed · Maks: $maxSpeed")
                    .setImage(speedBadge, Row.IMAGE_TYPE_LARGE)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Rota: ${telemetry.activeRoutePoints.size} GPS noktası")
                    .addText("Tırmanış: ${telemetry.elevationGainMeters.toInt()} m · Sert Fren: ${telemetry.hardBrakeCount} · Ani Gaz: ${telemetry.hardAccelCount}")
                    .setImage(routeBadge, Row.IMAGE_TYPE_LARGE)
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(toggleLabel)
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener {
                        telemetryRepo.startOrToggleTrip()
                        invalidate()
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(if (hasDataToSave) "Kaydet" else carContext.getString(R.string.car_action_reset))
                    .setOnClickListener {
                        if (hasDataToSave) {
                            screenScope?.launch {
                                val savedId = telemetryRepo.finishAndSaveTrip(settings.gaugeStyle)
                                if (savedId != null) {
                                    CarToast.makeText(
                                        carContext,
                                        "Yolculuk geçmişe kaydedildi!",
                                        CarToast.LENGTH_SHORT
                                    ).show()
                                }
                                invalidate()
                            }
                        } else {
                            telemetryRepo.resetTrip()
                            invalidate()
                        }
                    }
                    .build()
            )

        if (carContext.carAppApiLevel >= 4) {
            val routeBmp = GaugeBitmapRenderer.renderRouteBitmap(
                context = carContext,
                points = telemetry.activeRoutePoints,
                distanceMeters = telemetry.distanceMeters,
                durationSeconds = telemetry.elapsedSeconds,
                maxSpeedMps = telemetry.maxSpeedMps,
                unit = unit,
                isLiveRecording = telemetry.tripState == TripState.RUNNING
            )
            paneBuilder.setImage(
                CarIcon.Builder(IconCompat.createWithBitmap(routeBmp)).build()
            )
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(carContext.getString(R.string.car_trip_title))
            .setHeaderAction(Action.BACK)
            .build()
    }
}
