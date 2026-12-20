package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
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
import com.example.data.CoPilotMessage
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

class CarHomeScreen(carContext: CarContext) : Screen(carContext) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)

    private var telemetry = DriveTelemetry()
    private var settings = AppSettings()
    private var latestAiMessage: CoPilotMessage? = null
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
                    settingsRepo.settingsFlow.collectLatest {
                        val styleChanged = settings.gaugeStyle != it.gaugeStyle
                        settings = it
                        if (styleChanged) invalidate()
                    }
                }
                scope.launch {
                    telemetryRepo.latestAssistantMessage.collectLatest { msg ->
                        latestAiMessage = msg
                        invalidate()
                    }
                }
                // Safe periodic cockpit refresh obeying Android Auto template discipline
                scope.launch {
                    while (isActive) {
                        invalidate()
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
        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val distStr = NavigationHelper.formatDistance(telemetry.distanceMeters, unit)
        val durStr = NavigationHelper.formatDuration(telemetry.elapsedSeconds)
        val maxStr = "${NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit)} ${unit.label}"
        val headingStr = "${telemetry.formattedHeadingCardinal()} ${telemetry.formattedHeadingDegrees()}"
        val statusText = when (telemetry.tripState) {
            TripState.RUNNING -> "Kayıt Aktif · ${telemetry.activeRoutePoints.size} nokta"
            TripState.PAUSED -> "Kayıt Duraklatıldı · $distStr"
            TripState.IDLE -> "Hazır · $headingStr"
        }

        val toggleLabel = when (telemetry.tripState) {
            TripState.RUNNING -> carContext.getString(R.string.car_action_pause)
            TripState.PAUSED -> "Devam"
            TripState.IDLE -> carContext.getString(R.string.car_action_start)
        }

        val aiLine = latestAiMessage?.text
            ?: "Maks: $maxStr · Limit: ${settings.speedLimitValue} ${unit.label}"

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("$speedInt ${unit.label} · ${settings.gaugeStyle.displayName}")
                    .addText("$distStr · $durStr · $statusText")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(latestAiMessage?.eventType?.titleTr ?: "Kokpit Durumu")
                    .addText(aiLine)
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
                    .setTitle(carContext.getString(R.string.car_action_gauge))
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
                        invalidate()
                    }
                    .build()
            )

        // Pane.Builder.setImage() requires Car App API 4+
        if (carContext.carAppApiLevel >= 4) {
            val gaugeBitmap = GaugeBitmapRenderer.renderCockpitGaugeBitmap(
                context = carContext,
                telemetry = telemetry,
                style = settings.gaugeStyle,
                unit = unit,
                speedLimit = settings.speedLimitValue
            )
            paneBuilder.setImage(
                CarIcon.Builder(IconCompat.createWithBitmap(gaugeBitmap)).build()
            )
        }

        // ActionStrip: strictly max 2 icon-only buttons for full Android Auto host compatibility
        val actionStrip = ActionStrip.Builder()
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

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(carContext.getString(R.string.car_home_title))
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)
            .build()
    }
}
