package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY startTimeMs DESC")
    fun observeAllTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :tripId LIMIT 1")
    fun observeTripById(tripId: Long): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE id = :tripId LIMIT 1")
    suspend fun getTripById(tripId: Long): TripEntity?

    @Query("SELECT * FROM trips ORDER BY startTimeMs DESC LIMIT :limit")
    suspend fun getRecentTrips(limit: Int): List<TripEntity>

    @Query("SELECT * FROM trips ORDER BY startTimeMs DESC")
    suspend fun getAllTripsOnce(): List<TripEntity>

    @Query("SELECT * FROM trips WHERE startTimeMs = :startTimeMs LIMIT 1")
    suspend fun findByStartTimeMs(startTimeMs: Long): TripEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrip(trip: TripEntity): Long

    @Query("UPDATE trips SET title = :title WHERE id = :tripId")
    suspend fun renameTrip(tripId: Long, title: String)

    @Query("DELETE FROM trips WHERE id = :tripId")
    suspend fun deleteTripById(tripId: Long)

    @Query("DELETE FROM trips")
    suspend fun clearAllTrips()
}
