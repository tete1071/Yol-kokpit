package com.example.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarToast
import androidx.car.app.R as CarAppR
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.data.DriveTelemetryRepository
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class YolKokpitCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (isDebuggable) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(CarAppR.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(sessionInfo: SessionInfo): Session {
        return YolKokpitCarSession()
    }
}

class YolKokpitCarSession : Session() {
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var telemetryRepoRef: DriveTelemetryRepository? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                telemetryRepoRef?.onCarSessionDisconnected()
                sessionScope.cancel()
            }
        })
    }

    override fun onCreateScreen(intent: Intent): Screen {
        val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
        telemetryRepoRef = telemetryRepo
        val settingsRepo = SettingsRepository.getInstance(carContext)
        telemetryRepo.onCarSessionConnected()
        telemetryRepo.startTracking()

        sessionScope.launch {
            val autoStart = runCatching { settingsRepo.settingsFlow.first().autoRecordOnCarConnect }
                .getOrDefault(true)
            if (autoStart) {
                val started = telemetryRepo.startAutoRecordingIfIdle()
                if (started) {
                    CarToast.makeText(
                        carContext,
                        "Yol kaydı otomatik başladı",
                        CarToast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        return CarHomeScreen(carContext)
    }
}
