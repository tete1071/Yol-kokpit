package com.example.media

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "m3u_playlists")
data class M3uPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sourceUrl: String?,
    val channelCount: Int,
    val lastUpdatedMs: Long
)

@Entity(tableName = "media_channels")
data class MediaChannelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val streamUrl: String,
    val typeName: String,
    val groupTitle: String,
    val logoUrl: String,
    val playlistId: Long? = null,
    val sortOrder: Int = 0
)

@Entity(tableName = "favorite_channels")
data class FavoriteChannelEntity(
    @PrimaryKey val channelId: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface MediaDao {
    @Query("SELECT * FROM m3u_playlists ORDER BY lastUpdatedMs DESC")
    fun observePlaylists(): Flow<List<M3uPlaylistEntity>>

    @Query("SELECT * FROM m3u_playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylistById(id: Long): M3uPlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: M3uPlaylistEntity): Long

    @Query("UPDATE m3u_playlists SET channelCount = :count, lastUpdatedMs = :updatedMs WHERE id = :id")
    suspend fun updatePlaylistMeta(id: Long, count: Int, updatedMs: Long)

    @Query("DELETE FROM m3u_playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM media_channels ORDER BY sortOrder ASC, name ASC")
    fun observeCustomChannels(): Flow<List<MediaChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<MediaChannelEntity>)

    @Query("DELETE FROM media_channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsForPlaylist(playlistId: Long)

    @Query("DELETE FROM media_channels WHERE id = :channelId")
    suspend fun deleteChannelById(channelId: String)

    @Query("SELECT channelId FROM favorite_channels")
    fun observeFavoriteIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(fav: FavoriteChannelEntity)

    @Query("DELETE FROM favorite_channels WHERE channelId = :channelId")
    suspend fun removeFavorite(channelId: String)
}

@Database(
    entities = [M3uPlaylistEntity::class, MediaChannelEntity::class, FavoriteChannelEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MediaDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: MediaDatabase? = null

        fun getInstance(context: Context): MediaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MediaDatabase::class.java,
                    "yolkokpit_media.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
