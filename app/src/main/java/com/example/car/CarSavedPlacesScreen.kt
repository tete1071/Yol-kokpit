package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarSavedPlacesScreen(carContext: CarContext) : Screen(carContext) {

    private val settingsRepository = SettingsRepository.getInstance(carContext)
    private var settings = AppSettings()
    private var observerScope: CoroutineScope? = null
    private var collectJob: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                observerScope = scope
                collectJob = scope.launch {
                    settingsRepository.settingsFlow.collectLatest { loaded ->
                        settings = loaded
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                collectJob?.cancel()
                collectJob = null
                observerScope?.cancel()
                observerScope = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        val validShortcuts = settings.allShortcuts.filter { it.address.isNotBlank() }

        if (validShortcuts.isEmpty()) {
            return MessageTemplate.Builder(carContext.getString(R.string.car_no_saved_address))
                .setTitle(carContext.getString(R.string.car_cat_saved))
                .setHeaderAction(Action.BACK)
                .setIcon(
                    CarIcon.Builder(
                        IconCompat.createWithResource(carContext, R.drawable.ic_car_saved)
                    ).build()
                )
                .build()
        }

        val listBuilder = ItemList.Builder()

        validShortcuts.forEach { shortcut ->
            val accentHex = when (shortcut.id) {
                "home" -> "#FFD026"
                "work" -> "#00D4FF"
                "favorite" -> "#C084FC"
                else -> "#2EE59D"
            }
            val badgeIcon = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(carContext, R.drawable.ic_car_saved, accentHex)
                )
            ).build()
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(shortcut.label)
                    .addText(shortcut.address)
                    .setImage(badgeIcon, Row.IMAGE_TYPE_LARGE)
                    .setOnClickListener {
                        val launched = NavigationHelper.launchCarNavigation(carContext, shortcut.address)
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
            .setTitle(carContext.getString(R.string.car_cat_saved))
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
