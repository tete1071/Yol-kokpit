package com.example.car

import androidx.car.app.CarContext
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
import com.example.ai.CoPilotAiRepository
import com.example.data.AppSettings
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetryRepository
import com.example.data.DrivingEventType
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarAssistantScreen(carContext: CarContext) : Screen(carContext) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val aiRepo = CoPilotAiRepository.getInstance()

    private var settings = AppSettings()
    private var latestMessage: CoPilotMessage? = null
    private var isLoading = false
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { settings = it }
                }
                scope.launch {
                    telemetryRepo.latestAssistantMessage.collectLatest { msg ->
                        latestMessage = msg
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    private fun triggerEvent(type: DrivingEventType) {
        if (isLoading) return
        val scope = screenScope ?: return
        isLoading = true
        invalidate()
        scope.launch {
            try {
                val reply = aiRepo.streamCommentary(
                    eventType = type,
                    driverName = settings.driverName,
                    humorLevel = settings.humorLevel,
                    telemetry = telemetryRepo.telemetry.value,
                    unit = settings.speedUnit,
                    speedLimit = settings.speedLimitValue,
                    isManualPreview = false,
                    onChunk = { }
                )
                val msg = CoPilotMessage(
                    id = System.currentTimeMillis(),
                    eventType = type,
                    text = reply.ifBlank { "Yola hazırız!" }
                )
                telemetryRepo.updateLatestAssistantMessage(msg)
            } catch (e: Exception) {
                telemetryRepo.updateLatestAssistantMessage(
                    CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = type,
                        text = e.localizedMessage ?: "Asistan yanıt veremedi.",
                        isError = true
                    )
                )
            } finally {
                isLoading = false
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val currentText = latestMessage?.text
            ?: if (settings.driverName.isNotBlank()) {
                "${settings.driverName}, selamlamak veya trafiği değerlendirmek için dokun."
            } else {
                "Hoş geldin! Selamlamak veya trafiği değerlendirmek için dokun."
            }
        val titleLine = latestMessage?.eventType?.titleTr ?: carContext.getString(R.string.car_assistant_title)

        val pane = if (isLoading) {
            Pane.Builder()
                .setLoading(true)
                .build()
        } else {
            val builder = Pane.Builder()
                .addRow(
                    Row.Builder()
                        .setTitle(titleLine)
                        .addText(currentText)
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.car_action_greet))
                        .setBackgroundColor(CarColor.PRIMARY)
                        .setOnClickListener { triggerEvent(DrivingEventType.WELCOME) }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.car_action_traffic))
                        .setOnClickListener { triggerEvent(DrivingEventType.TRAFFIC_CHECK) }
                        .build()
                )

            if (carContext.carAppApiLevel >= 4) {
                val telemetry = telemetryRepo.telemetry.value
                val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, settings.speedUnit)
                val orbBmp = GaugeBitmapRenderer.renderAssistantCardBitmap(
                    context = carContext,
                    eventType = latestMessage?.eventType,
                    speedInt = speedInt,
                    unitLabel = settings.speedUnit.label,
                    slopePercent = telemetry.slopePercent,
                    gaugeStyle = settings.gaugeStyle
                )
                builder.setImage(
                    CarIcon.Builder(IconCompat.createWithBitmap(orbBmp)).build()
                )
            }

            builder.build()
        }

        return PaneTemplate.Builder(pane)
            .setTitle(carContext.getString(R.string.car_cat_assistant))
            .setHeaderAction(Action.BACK)
            .build()
    }
}
