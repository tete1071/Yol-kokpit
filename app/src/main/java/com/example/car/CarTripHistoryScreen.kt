package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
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

class CarTripHistoryScreen(carContext: CarContext) : Screen(carContext) {

    private val tripRepo = TripHistoryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)

    private var trips: List<TripEntity> = emptyList()
    private var settings = AppSettings()
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    tripRepo.allTrips.collectLatest {
                        trips = it
                        invalidate()
                    }
                }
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
        if (trips.isEmpty()) {
            return MessageTemplate.Builder("Henüz kayıtlı yolculuk yok. Kokpit ekranından 'Başlat' ile kaydı açıp bitirince burada görünür.")
                .setTitle("Geçmiş Yolculuklar")
                .setHeaderAction(Action.BACK)
                .setIcon(
                    CarIcon.Builder(
                        IconCompat.createWithResource(carContext, R.drawable.ic_car_history)
                    ).build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Rota Kaydı")
                        .setOnClickListener {
                            screenManager.push(CarTripSummaryScreen(carContext))
                        }
                        .build()
                )
                .build()
        }

        val unit = settings.speedUnit
        val listBuilder = ItemList.Builder()
        val accentColor = GaugeBitmapRenderer.accentColorFor(settings.gaugeStyle)

        val totalDistStr = NavigationHelper.formatDistance(trips.sumOf { it.distanceMeters }, unit)
        val topMps = maxOf(settings.allTimeTopSpeedMps, trips.maxOfOrNull { it.maxSpeedMps } ?: 0f)
        val topStr = if (topMps >= 1f) "${NavigationHelper.formatSpeedInt(topMps, unit)} ${unit.label}" else "—"
        val bestZeroHundred = settings.formattedBestZeroToHundred()
        val recordBadge = CarIcon.Builder(
            IconCompat.createWithBitmap(
                GaugeBitmapRenderer.renderRowIconBadge(carContext, R.drawable.ic_car_gauge, "#FFD026")
            )
        ).build()
        listBuilder.addItem(
            Row.Builder()
                .setTitle("Rekorlar · Toplam $totalDistStr")
                .addText("En Yüksek: $topStr · En İyi 0–100: $bestZeroHundred")
                .setImage(recordBadge, Row.IMAGE_TYPE_LARGE)
                .build()
        )

        // Keep safely within typical Android Auto list limit (1 summary + 5 recent trips)
        trips.take(5).forEach { trip ->
            val distStr = NavigationHelper.formatDistance(trip.distanceMeters, unit)
            val durStr = NavigationHelper.formatDurationMinutesTr(trip.durationSeconds)
            val maxStr = "${NavigationHelper.formatSpeedInt(trip.maxSpeedMps, unit)} ${unit.label}"
            val thumb = GaugeBitmapRenderer.renderRouteThumbnail(
                points = trip.decodePoints(),
                accentColor = accentColor,
                distanceBadge = distStr
            )
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(trip.title)
                    .addText("$durStr · Maks $maxStr · ${trip.routePointsCount} nokta")
                    .setImage(
                        CarIcon.Builder(IconCompat.createWithBitmap(thumb)).build(),
                        Row.IMAGE_TYPE_LARGE
                    )
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarTripDetailScreen(carContext, trip))
                    }
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle("Geçmiş & Rekor (${trips.size})")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
