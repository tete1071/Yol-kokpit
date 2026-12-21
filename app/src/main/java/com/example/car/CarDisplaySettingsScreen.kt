package com.example.car

import android.graphics.Color
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.data.AppSettings
import com.example.data.ClusterLayoutMode
import com.example.data.ClusterTheme
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Auto screen allowing drivers to switch widescreen Split-View Layout Mode
 * (Kadran, Canlı Harita, Eko & Skor, Yol Bilgisayarı) and Color Theme palette.
 */
class CarDisplaySettingsScreen(carContext: CarContext) : Screen(carContext) {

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
        val layoutList = ItemList.Builder()
        ClusterLayoutMode.entries.forEach { mode ->
            val selected = settings.clusterLayoutMode == mode
            val badge = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(
                        carContext,
                        when (mode) {
                            ClusterLayoutMode.CLASSIC_CENTER -> R.drawable.ic_car_gauge
                            ClusterLayoutMode.SPLIT_MAP -> R.drawable.ic_car_dashboard
                            ClusterLayoutMode.ECO_SCORE -> R.drawable.ic_car_ev
                            ClusterLayoutMode.TRIP_COMPUTER -> R.drawable.ic_car_history
                        },
                        if (selected) "#2EE59D" else "#4EA8FF"
                    )
                )
            ).build()
            layoutList.addItem(
                Row.Builder()
                    .setTitle(if (selected) "✓ ${mode.displayName}" else mode.displayName)
                    .addText(mode.subtitle)
                    .setImage(badge, Row.IMAGE_TYPE_LARGE)
                    .setOnClickListener {
                        screenScope?.launch { settingsRepo.setClusterLayoutMode(mode) }
                        CarToast.makeText(carContext, "Düzen: ${mode.displayName}", CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
        }

        val themeList = ItemList.Builder()
        ClusterTheme.entries.forEach { theme ->
            val selected = settings.clusterTheme == theme
            val swatch = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(
                        carContext,
                        R.drawable.ic_car_assistant,
                        theme.primaryHex
                    )
                )
            ).build()
            themeList.addItem(
                Row.Builder()
                    .setTitle(if (selected) "✓ ${theme.displayName}" else theme.displayName)
                    .addText(theme.subtitle)
                    .setImage(swatch, Row.IMAGE_TYPE_LARGE)
                    .setOnClickListener {
                        screenScope?.launch { settingsRepo.setClusterTheme(theme) }
                        CarToast.makeText(carContext, "Tema: ${theme.displayName}", CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle("Görünüm & Tema")
            .setHeaderAction(Action.BACK)
            .addSectionedList(SectionedItemList.create(layoutList.build(), "Ekran Düzeni"))
            .addSectionedList(SectionedItemList.create(themeList.build(), "Renk Teması"))
            .build()
    }
}
