package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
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
                // Safe periodic refresh honoring Android Auto template update discipline
                scope.launch {
                    while (isActive) {
                        invalidate()
                        delay(2000L)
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
        val heading = "${telemetry.formattedHeadingCardinal()} (${telemetry.formattedHeadingDegrees()})"

        val toggleLabel = if (telemetry.tripState == TripState.RUNNING) {
            carContext.getString(R.string.car_action_pause)
        } else {
            carContext.getString(R.string.car_action_start)
        }

        val pane = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("$currentSpeed ${unit.label}")
                    .addText("Yön: $heading · Ort: $avgSpeed")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Mesafe: $distance")
                    .addText("Süre: $duration · Maks: $maxSpeed")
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
                    .setTitle(carContext.getString(R.string.car_action_reset))
                    .setOnClickListener {
                        telemetryRepo.resetTrip()
                        invalidate()
                    }
                    .build()
            )
            .build()

        return PaneTemplate.Builder(pane)
            .setTitle(carContext.getString(R.string.car_trip_title))
            .setHeaderAction(Action.BACK)
            .build()
    }
}
