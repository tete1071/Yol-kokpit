package com.example.service

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.car.app.connection.CarConnection
import com.example.data.CarConnectionStatus
import com.example.data.DriveTelemetryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for Android Auto / Car Mode connection events even when YolKokpit is not open on the
 * phone or car screen. Queries the official androidx.car.app.connection ContentProvider to confirm
 * the actual connection state before triggering background recording.
 */
class CarConnectionBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val pendingResult = goAsync()

        scope.launch {
            try {
                val repo = DriveTelemetryRepository.getInstance(appContext)
                when (action) {
                    ACTION_CAR_CONNECTION_UPDATED -> {
                        val state = queryCarConnectionState(appContext)
                        when (state) {
                            CarConnection.CONNECTION_TYPE_PROJECTION -> {
                                repo.handleBackgroundCarConnectionDetected(
                                    CarConnectionStatus.ANDROID_AUTO_PROJECTION
                                )
                            }
                            CarConnection.CONNECTION_TYPE_NATIVE -> {
                                repo.handleBackgroundCarConnectionDetected(
                                    CarConnectionStatus.AUTOMOTIVE_OS
                                )
                            }
                            CarConnection.CONNECTION_TYPE_NOT_CONNECTED -> {
                                repo.handleBackgroundCarDisconnected()
                            }
                        }
                    }
                    UiModeManager.ACTION_ENTER_CAR_MODE -> {
                        val state = queryCarConnectionState(appContext)
                        val mapped = if (state == CarConnection.CONNECTION_TYPE_NATIVE) {
                            CarConnectionStatus.AUTOMOTIVE_OS
                        } else {
                            CarConnectionStatus.ANDROID_AUTO_PROJECTION
                        }
                        repo.handleBackgroundCarConnectionDetected(mapped)
                    }
                    UiModeManager.ACTION_EXIT_CAR_MODE -> {
                        val state = queryCarConnectionState(appContext)
                        if (state == null || state == CarConnection.CONNECTION_TYPE_NOT_CONNECTED) {
                            repo.handleBackgroundCarDisconnected()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed handling $action: ${e.message}")
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private fun queryCarConnectionState(context: Context): Int? {
        return runCatching {
            val uri = Uri.parse(CONNECTION_PROVIDER_URI)
            context.contentResolver.query(
                uri,
                arrayOf(CarConnection.CAR_CONNECTION_STATE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val colIdx = cursor.getColumnIndex(CarConnection.CAR_CONNECTION_STATE)
                    if (colIdx >= 0) cursor.getInt(colIdx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        private const val TAG = "CarConnReceiver"
        const val ACTION_CAR_CONNECTION_UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
        private const val CONNECTION_PROVIDER_URI = "content://androidx.car.app.connection"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
