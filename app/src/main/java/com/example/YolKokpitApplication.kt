package com.example

import android.app.Application
import android.app.UiModeManager
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.example.data.DriveTelemetryRepository
import com.example.service.CarConnectionBroadcastReceiver
import com.example.service.TripRecordingService

/**
 * Starts Android Auto connection observation and dynamic broadcast listening as soon as the app
 * process starts, so automatic recording triggers without opening MainActivity or CarHomeScreen.
 */
class YolKokpitApplication : Application() {

    private var carConnectionReceiver: CarConnectionBroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        TripRecordingService.ensureNotificationChannels(this)
        DriveTelemetryRepository.getInstance(this).startCarConnectionObserver()
        registerDynamicCarReceiver()
    }

    private fun registerDynamicCarReceiver() {
        if (carConnectionReceiver != null) return
        val receiver = CarConnectionBroadcastReceiver()
        val filter = IntentFilter().apply {
            addAction(CarConnectionBroadcastReceiver.ACTION_CAR_CONNECTION_UPDATED)
            addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
            addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            carConnectionReceiver = receiver
        }
    }
}
