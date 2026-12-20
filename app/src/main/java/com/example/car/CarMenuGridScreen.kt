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
import com.example.data.TripHistoryRepository
import com.example.data.YolKokpitCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarMenuGridScreen(carContext: CarContext) : Screen(carContext) {

    private val tripRepo = TripHistoryRepository.getInstance(carContext)
    private var savedTripsCount = 0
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

        // 1. Gauge Style Picker
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Kadran Stili")
                .setText("4 farklı tema")
                .setImage(tileIcon(R.drawable.ic_car_gauge, "#00D4FF"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarGaugePickerScreen(carContext))
                }
                .build()
        )

        // 2. Live Route Tracking & Save
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Rota Kaydı")
                .setText("Canlı iz & kaydet")
                .setImage(tileIcon(R.drawable.ic_car_dashboard, "#2EE59D"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarTripSummaryScreen(carContext))
                }
                .build()
        )

        // 3. Past Trips History
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Geçmiş Yollar")
                .setText(if (savedTripsCount > 0) "$savedTripsCount kayıt" else "Henüz kayıt yok")
                .setImage(
                    tileIcon(
                        R.drawable.ic_car_history,
                        "#FFB020",
                        badge = savedTripsCount.takeIf { it > 0 }?.toString()
                    ),
                    GridItem.IMAGE_TYPE_LARGE
                )
                .setOnClickListener {
                    screenManager.push(CarTripHistoryScreen(carContext))
                }
                .build()
        )

        // 4. AI Co-Pilot Assistant
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_assistant))
                .setText("Esprili yorumlar")
                .setImage(tileIcon(R.drawable.ic_car_assistant, "#C084FC"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarAssistantScreen(carContext))
                }
                .build()
        )

        // 5. Saved Route Shortcuts
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_saved))
                .setText("Ev, İş & Favori")
                .setImage(tileIcon(R.drawable.ic_car_saved, "#FFD06E"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    screenManager.push(CarSavedPlacesScreen(carContext))
                }
                .build()
        )

        // 6. Nearby Fuel & Charging
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle("Akaryakıt")
                .setText("İstasyon bul")
                .setImage(tileIcon(R.drawable.ic_car_fuel, "#FF6B6B"), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    val fuelCat = YolKokpitCatalog.categories.first { it.id == "fuel" }
                    screenManager.push(CarCategoryListScreen(carContext, fuelCat))
                }
                .build()
        )

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_ev)
                        ).build()
                    )
                    .setOnClickListener {
                        val evCat = YolKokpitCatalog.categories.first { it.id == "ev" }
                        screenManager.push(CarCategoryListScreen(carContext, evCat))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_hospital)
                        ).build()
                    )
                    .setOnClickListener {
                        val hospitalCat = YolKokpitCatalog.categories.first { it.id == "hospital" }
                        screenManager.push(CarCategoryListScreen(carContext, hospitalCat))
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
