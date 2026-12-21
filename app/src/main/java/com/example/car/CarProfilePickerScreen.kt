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
import com.example.R
import com.example.data.AppSettings
import com.example.data.DriveProfile
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * One-tap Drive Profile selector for Android Auto: switches layout mode,
 * gauge style, color theme, and co-pilot humor tone simultaneously.
 */
class CarProfilePickerScreen(carContext: CarContext) : Screen(carContext) {

    private val settingsRepo = SettingsRepository.getInstance(carContext)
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

        DriveProfile.entries.forEach { profile ->
            val selected = settings.driveProfile == profile
            val iconRes = when (profile) {
                DriveProfile.CITY -> R.drawable.ic_car_dashboard
                DriveProfile.HIGHWAY -> R.drawable.ic_car_history
                DriveProfile.PERFORMANCE -> R.drawable.ic_car_gauge
                DriveProfile.ECO -> R.drawable.ic_car_ev
            }
            val iconBmp = GaugeBitmapRenderer.renderMenuTileBitmap(
                context = carContext,
                iconRes = iconRes,
                accentHex = profile.theme.primaryHex,
                badgeLabel = if (selected) "AKTİF" else null
            )
            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(if (selected) "✓ ${profile.displayName}" else profile.displayName)
                    .setText(profile.subtitle)
                    .setImage(
                        CarIcon.Builder(IconCompat.createWithBitmap(iconBmp)).build(),
                        GridItem.IMAGE_TYPE_LARGE
                    )
                    .setOnClickListener {
                        screenScope?.launch { settingsRepo.applyDriveProfile(profile) }
                        CarToast.makeText(
                            carContext,
                            "Profil: ${profile.displayName}",
                            CarToast.LENGTH_SHORT
                        ).show()
                        screenManager.pop()
                    }
                    .build()
            )
        }

        return GridTemplate.Builder()
            .setTitle("Sürüş Profili Seç")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
