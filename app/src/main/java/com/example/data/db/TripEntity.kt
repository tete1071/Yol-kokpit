package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.RouteCodec
import com.example.data.RoutePoint

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Float,
    val maxSlopePercent: Float,
    val elevationGainMeters: Double,
    val hardBrakeCount: Int,
    val hardAccelCount: Int,
    val stopGoCount: Int,
    val startLat: Double?,
    val startLng: Double?,
    val endLat: Double?,
    val endLng: Double?,
    val routePointsCount: Int,
    val encodedRoute: String,
    val gaugeStyleName: String
) {
    fun decodePoints(): List<RoutePoint> = RouteCodec.decode(encodedRoute)
}
