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
import com.example.R
import com.example.data.YolKokpitCatalog

class CarHomeScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val gridBuilder = ItemList.Builder()

        val featuredCategories = YolKokpitCatalog.categories.take(3)
        featuredCategories.forEach { category ->
            gridBuilder.addItem(
                GridItem.Builder()
                    .setTitle(category.title)
                    .setImage(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, category.carIconRes)
                        ).build()
                    )
                    .setOnClickListener {
                        screenManager.push(CarCategoryListScreen(carContext, category))
                    }
                    .build()
            )
        }

        // AI Witty Co-Pilot tile
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_assistant))
                .setImage(
                    CarIcon.Builder(
                        IconCompat.createWithResource(carContext, R.drawable.ic_car_assistant)
                    ).build()
                )
                .setOnClickListener {
                    screenManager.push(CarAssistantScreen(carContext))
                }
                .build()
        )

        // Saved routes tile
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_saved))
                .setImage(
                    CarIcon.Builder(
                        IconCompat.createWithResource(carContext, R.drawable.ic_car_saved)
                    ).build()
                )
                .setOnClickListener {
                    screenManager.push(CarSavedPlacesScreen(carContext))
                }
                .build()
        )

        // Live cockpit summary tile
        gridBuilder.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_cat_trip))
                .setImage(
                    CarIcon.Builder(
                        IconCompat.createWithResource(carContext, R.drawable.ic_car_dashboard)
                    ).build()
                )
                .setOnClickListener {
                    screenManager.push(CarTripSummaryScreen(carContext))
                }
                .build()
        )

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_service)
                        ).build()
                    )
                    .setOnClickListener {
                        val serviceCat = YolKokpitCatalog.categories.first { it.id == "service" }
                        screenManager.push(CarCategoryListScreen(carContext, serviceCat))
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
            .setTitle(carContext.getString(R.string.car_home_title))
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)
            .setSingleList(gridBuilder.build())
            .build()
    }
}
