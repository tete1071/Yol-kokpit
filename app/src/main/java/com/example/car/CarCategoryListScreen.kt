package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import com.example.R
import com.example.data.NavigationHelper
import com.example.data.PoiCategory

class CarCategoryListScreen(
    carContext: CarContext,
    private val category: PoiCategory
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val categoryIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, category.carIconRes)
        ).build()

        category.subQueries.forEach { sub ->
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(sub.title)
                    .addText(sub.subtitle)
                    .setImage(categoryIcon)
                    .setBrowsable(false)
                    .setOnClickListener {
                        val launched = NavigationHelper.launchCarNavigation(carContext, sub.query)
                        if (!launched) {
                            CarToast.makeText(
                                carContext,
                                carContext.getString(R.string.car_nav_error),
                                CarToast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle(category.title)
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
