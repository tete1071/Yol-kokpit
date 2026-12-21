package com.example.data

import android.content.Context
import com.example.data.db.TripDao
import com.example.data.db.TripEntity
import com.example.data.db.YolKokpitDatabase
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TripHistoryRepository private constructor(
    private val appContext: Context,
    private val tripDao: TripDao
) {

    val allTrips: Flow<List<TripEntity>> = tripDao.observeAllTrips()

    fun observeTrip(id: Long): Flow<TripEntity?> = tripDao.observeTripById(id)

    suspend fun getTrip(id: Long): TripEntity? = tripDao.getTripById(id)

    suspend fun getAllTripsOnce(): List<TripEntity> = tripDao.getAllTripsOnce()

    suspend fun syncCloudTrip(cloudTrip: TripEntity) {
        val existing = tripDao.findByStartTimeMs(cloudTrip.startTimeMs)
        if (existing == null) {
            tripDao.insertTrip(cloudTrip.copy(id = 0L))
        } else if (existing.title != cloudTrip.title && cloudTrip.title.isNotBlank()) {
            tripDao.renameTrip(existing.id, cloudTrip.title)
        }
    }

    suspend fun saveRecordedTrip(
        telemetry: DriveTelemetry,
        gaugeStyle: GaugeStyle,
        customTitle: String? = null
    ): Long {
        val now = System.currentTimeMillis()
        val startMs = if (telemetry.tripStartTimeMs > 0L) telemetry.tripStartTimeMs else (now - telemetry.elapsedSeconds * 1000L)
        val pts = RouteCodec.downsample(telemetry.activeRoutePoints, maxPoints = 400)
        val firstPt = pts.firstOrNull()
        val lastPt = pts.lastOrNull()
        val formattedTitle = customTitle?.takeIf { it.isNotBlank() } ?: buildDefaultTitle(startMs)

        val entity = TripEntity(
            title = formattedTitle,
            startTimeMs = startMs,
            endTimeMs = now,
            durationSeconds = telemetry.elapsedSeconds,
            distanceMeters = telemetry.distanceMeters,
            avgSpeedMps = telemetry.averageSpeedMps,
            maxSpeedMps = telemetry.maxSpeedMps,
            maxSlopePercent = telemetry.maxSlopePercent,
            elevationGainMeters = telemetry.elevationGainMeters,
            hardBrakeCount = telemetry.hardBrakeCount,
            hardAccelCount = telemetry.hardAccelCount,
            stopGoCount = telemetry.recentStopGoCount,
            startLat = firstPt?.lat ?: telemetry.latitude,
            startLng = firstPt?.lng ?: telemetry.longitude,
            endLat = lastPt?.lat ?: telemetry.latitude,
            endLng = lastPt?.lng ?: telemetry.longitude,
            routePointsCount = pts.size,
            encodedRoute = RouteCodec.encode(pts),
            gaugeStyleName = gaugeStyle.name
        )
        val insertedId = tripDao.insertTrip(entity)
        runCatching {
            com.example.cloud.CloudSyncManager.getInstance(appContext).pushTripAsync(entity.copy(id = insertedId))
        }
        return insertedId
    }

    suspend fun renameTrip(id: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) {
            val existing = tripDao.getTripById(id)
            tripDao.renameTrip(id, clean)
            if (existing != null) {
                runCatching {
                    com.example.cloud.CloudSyncManager.getInstance(appContext)
                        .renameTripAsync(existing.startTimeMs, clean)
                }
            }
        }
    }

    suspend fun deleteTrip(id: Long) {
        val existing = tripDao.getTripById(id)
        tripDao.deleteTripById(id)
        if (existing != null) {
            runCatching {
                com.example.cloud.CloudSyncManager.getInstance(appContext)
                    .deleteTripAsync(existing.startTimeMs)
            }
        }
    }

    suspend fun clearAllTrips() {
        tripDao.clearAllTrips()
        runCatching {
            com.example.cloud.CloudSyncManager.getInstance(appContext).clearAllTripsAsync()
        }
    }

    private fun buildDefaultTitle(startMs: Long): String {
        val hour = SimpleDateFormat("HH", Locale.getDefault()).format(Date(startMs)).toIntOrNull() ?: 12
        val period = when (hour) {
            in 5..10 -> "Sabah Sürüşü"
            in 11..16 -> "Gün İçi Sürüşü"
            in 17..21 -> "Akşam Sürüşü"
            else -> "Gece Sürüşü"
        }
        val datePart = SimpleDateFormat("d MMM HH:mm", Locale("tr", "TR")).format(Date(startMs))
        return "$period · $datePart"
    }

    companion object {
        @Volatile
        private var INSTANCE: TripHistoryRepository? = null

        fun getInstance(context: Context): TripHistoryRepository {
            return INSTANCE ?: synchronized(this) {
                val app = context.applicationContext
                val db = YolKokpitDatabase.getInstance(app)
                INSTANCE ?: TripHistoryRepository(app, db.tripDao()).also { INSTANCE = it }
            }
        }
    }
}
