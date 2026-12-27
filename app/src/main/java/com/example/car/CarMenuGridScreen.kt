package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.data.AppSettings
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.SettingsRepository
import com.example.data.TripHistoryRepository
import com.example.data.TripState
import com.example.data.YolKokpitCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarMenuGridScreen(carContext: CarContext) : Screen(carContext) {

    private val tripRepo = TripHistoryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)

    private var savedTripsCount = 0
    private var settings = AppSettings()
    private var telemetry = DriveTelemetry()
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    tripRepo.allTrips.collectLatest { list ->
                        if (savedTripsCount != list.size) {
                            savedTripsCount = list.size
                            invalidate()
                        }
                    }
                }
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { loaded ->
                        settings = loaded
                        invalidate()
                    }
                }
                scope.launch {
                    telemetryRepo.telemetry.collectLatest { latest ->
                        val stateChanged = telemetry.tripState != latest.tripState
                        telemetry = latest
                        if (stateChanged) {
                            invalidate()
                        }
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
        val gridBuilder = ItemList.Builder()

        fun tileIcon(iconRes: Int, accentHex: String, badge: String? = null): CarIcon {
            val bmp = GaugeBitmapRenderer.renderMenuTileBitmap(carContext, iconRes, accentHex, badge)
            return CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()
        }

        val isRecording = telemetry.tripState == TripState.RUNNING
        val isPaused = telemetry.tripState == TripState.PAUSED
        val savedPlacesCount = settings.allShortcuts.count { it.address.isNotBlank() }

        // 1. Gauge Style Picker (7 styles!)
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Kadran Stili")
                .setText("${settings.gaugeStyle.displayName} (7 stil)")
                .setImage(tileIcon(R.drawable.ic_car_gauge, "#FFD026"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarGaugePickerScreen(carContext))
                }
                .build()
        )

        // 2. Display Layout & Color Theme
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Görünüm & Tema")
                .setText("${settings.clusterLayoutMode.displayName} · ${settings.clusterTheme.displayName}")
                .setImage(
                    tileIcon(R.drawable.ic_car_dashboard, settings.clusterTheme.primaryHex),
                    GridItem.IMAGE_TYPE_LARGE
                )
                .setOnClickListener {
                    screenManager.push(CarDisplaySettingsScreen(carContext))
                }
                .build()
        )

        // 3. Drive Profiles
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Sürüş Profili")
                .setText("Aktif: ${settings.driveProfile.displayName}")
                .setImage(
                    tileIcon(R.drawable.ic_car_ev, settings.driveProfile.theme.primaryHex, badge = "MOD"),
                    GridItem.IMAGE_TYPE_LARGE
                )
                .setOnClickListener {
                    screenManager.push(CarProfilePickerScreen(carContext))
                }
                .build()
        )

        // 4. Live Route Tracking & Save
        val recordAccent = if (isRecording) "#FF4D5E" else if (isPaused) "#FFB020" else "#2EE59D"
        val recordStatus = when {
            isRecording -> "● Kayıt aktif"
            isPaused -> "Duraklatıldı"
            settings.autoRecordOnCarConnect -> "Otomatik kayıt"
            else -> "Canlı iz & kaydet"
        }
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Rota Kaydı")
                .setText(recordStatus)
                .setImage(
                    tileIcon(
                        R.drawable.ic_car_record,
                        recordAccent,
                        badge = if (isRecording) "CANLI" else null
                    ),
                    GridItem.IMAGE_TYPE_LARGE
                )
                .setOnClickListener {
                    screenManager.push(CarTripSummaryScreen(carContext))
                }
                .build()
        )

        // 5. Past Trips History & Records
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Geçmiş & Rekor")
                .setText(if (savedTripsCount > 0) "$savedTripsCount kayıt" else "Henüz kayıt yok")
                .setImage(
                    tileIcon(
                        R.drawable.ic_car_history,
                        "#00D4FF",
                        badge = savedTripsCount.takeIf { it > 0 }?.toString()
                    ),
                    GridItem.IMAGE_TYPE_LARGE
                )
                .setOnClickListener {
                    screenManager.push(CarTripHistoryScreen(carContext))
                }
                .build()
        )

        // 6. Saved Places & Quick Routes
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_saved))
                .setText(if (savedPlacesCount > 0) "$savedPlacesCount kayıtlı yer" else "Ev, İş & Favori")
                .setImage(tileIcon(R.drawable.ic_car_saved, "#2EE59D"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarSavedPlacesScreen(carContext))
                }
                .build()
        )

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_saved)
                        ).build()
                    )
                    .setOnClickListener {
                        screenManager.push(CarSavedPlacesScreen(carContext))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_fuel)
                        ).build()
                    )
                    .setOnClickListener {
                        val fuelCat = YolKokpitCatalog.categories.first { it.id == "fuel" }
                        screenManager.push(CarCategoryListScreen(carContext, fuelCat))
                    }
                    .build()
            )
            .build()

        return GridTemplate.Builder()
            .setTitle("YolKokpit Menü")
            .setHeaderAction(Action.BACK)
            .setActionStrip(actionStrip)
            .setSingleList(gridBuilder.build())
            .build()
    }
}
