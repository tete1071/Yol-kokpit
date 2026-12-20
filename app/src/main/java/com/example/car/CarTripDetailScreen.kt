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
import com.example.data.AppSettings
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.TripHistoryRepository
import com.example.data.db.TripEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarTripDetailScreen(
    carContext: CarContext,
    private val trip: TripEntity
) : Screen(carContext) {

    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val tripRepo = TripHistoryRepository.getInstance(carContext)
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
        val unit = settings.speedUnit
        val distStr = NavigationHelper.formatDistance(trip.distanceMeters, unit)
        val durStr = NavigationHelper.formatDuration(trip.durationSeconds)
        val avgStr = NavigationHelper.formatSpeedDecimal(trip.avgSpeedMps, unit)
        val maxStr = "${NavigationHelper.formatSpeedInt(trip.maxSpeedMps, unit)} ${unit.label}"

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("$distStr · $durStr")
                    .addText("Ort: $avgStr · Maks: $maxStr · ${trip.routePointsCount} GPS noktası")
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Sürüş İstatistikleri")
                    .addText("Tırmanış: ${trip.elevationGainMeters.toInt()} m · Sert Fren: ${trip.hardBrakeCount} · Ani Gaz: ${trip.hardAccelCount}")
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Tamam")
                    .setBackgroundColor(CarColor.PRIMARY)
                    .setOnClickListener { screenManager.pop() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Sil")
                    .setOnClickListener {
                        screenScope?.launch {
                            tripRepo.deleteTrip(trip.id)
                            CarToast.makeText(carContext, "Yolculuk silindi", CarToast.LENGTH_SHORT).show()
                            screenManager.pop()
                        }
                    }
                    .build()
            )

        if (carContext.carAppApiLevel >= 4) {
            val routeBmp = GaugeBitmapRenderer.renderRouteBitmap(
                context = carContext,
                points = trip.decodePoints(),
                distanceMeters = trip.distanceMeters,
                durationSeconds = trip.durationSeconds,
                maxSpeedMps = trip.maxSpeedMps,
                unit = unit,
                isLiveRecording = false
            )
            paneBuilder.setImage(
                CarIcon.Builder(IconCompat.createWithBitmap(routeBmp)).build()
            )
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(trip.title)
            .setHeaderAction(Action.BACK)
            .build()
    }
}
