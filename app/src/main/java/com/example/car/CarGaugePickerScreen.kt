package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.data.AppSettings
import com.example.data.DriveTelemetryRepository
import com.example.data.GaugeStyle
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarGaugePickerScreen(carContext: CarContext) : Screen(carContext) {

    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private var settings = AppSettings()
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest {
                        settings = it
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

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val sampleTelemetry = telemetryRepo.telemetry.value.copy(
            currentSpeedMps = if (telemetryRepo.telemetry.value.currentSpeedMps > 2f) {
                telemetryRepo.telemetry.value.currentSpeedMps
            } else {
                24f // ~86 km/h preview needle angle when parked so users can clearly compare dials
            }
        )

        GaugeStyle.entries.forEach { style ->
            val isSelected = settings.gaugeStyle == style
            val previewBmp = GaugeBitmapRenderer.renderGaugeSelectionCard(
                context = carContext,
                telemetry = sampleTelemetry,
                style = style,
                unit = settings.speedUnit,
                speedLimit = settings.speedLimitValue,
                isSelected = isSelected
            )
            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(if (isSelected) "✓ ${style.displayName}" else style.displayName)
                    .setText(style.subtitle)
                    .setImage(
                        CarIcon.Builder(IconCompat.createWithBitmap(previewBmp)).build(),
                        GridItem.IMAGE_TYPE_LARGE
                    )
                    .setOnClickListener {
                        screenScope?.launch {
                            settingsRepo.setGaugeStyle(style)
                        }
                        CarToast.makeText(
                            carContext,
                            "Kadran seçildi: ${style.displayName}",
                            CarToast.LENGTH_SHORT
                        ).show()
                        screenManager.pop()
                    }
                    .build()
            )
        }

        return GridTemplate.Builder()
            .setTitle("Kadran Stili Seç")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
