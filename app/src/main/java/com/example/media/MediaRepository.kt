package com.example.media

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID

class MediaRepository private constructor(context: Context) {

    private val dao = MediaDatabase.getInstance(context).mediaDao()

    val playlistsFlow: Flow<List<M3uPlaylistSummary>> = dao.observePlaylists().map { list ->
        list.map {
            M3uPlaylistSummary(
                id = it.id,
                name = it.name,
                sourceUrl = it.sourceUrl,
                channelCount = it.channelCount,
                lastUpdatedMs = it.lastUpdatedMs
            )
        }
    }

    val allChannelsFlow: Flow<List<MediaChannel>> = combine(
        dao.observeCustomChannels(),
        dao.observeFavoriteIds()
    ) { customEntities, favoriteIds ->
        val favSet = favoriteIds.toSet()
        val builtIn = DefaultMediaCatalog.builtInChannels.map {
            it.copy(isFavorite = it.id in favSet)
        }
        val custom = customEntities.map { entity ->
            val type = runCatching { MediaChannelType.valueOf(entity.typeName) }
                .getOrDefault(MediaChannelType.TV)
            MediaChannel(
                id = entity.id,
                name = entity.name,
                streamUrl = entity.streamUrl,
                type = type,
                groupTitle = entity.groupTitle,
                logoUrl = entity.logoUrl,
                playlistId = entity.playlistId,
                isBuiltIn = false,
                isFavorite = entity.id in favSet
            )
        }
        builtIn + custom
    }

    suspend fun importM3uFromUrl(name: String, url: String): Result<Int> {
        val cleanUrl = url.trim()
        val raw = M3uParser.fetchFromUrl(cleanUrl).getOrElse { return Result.failure(it) }
        val entries = M3uParser.parse(raw)
        if (entries.isEmpty()) {
            return Result.failure(IllegalStateException("Listede geçerli TV veya radyo yayını bulunamadı."))
        }
        val playlistName = name.trim().ifBlank {
            cleanUrl.substringBefore('?').substringAfterLast('/')
                .removeSuffix(".m3u8").removeSuffix(".m3u")
                .ifBlank { "M3U Liste" }
        }
        val now = System.currentTimeMillis()
        val playlistId = dao.insertPlaylist(
            M3uPlaylistEntity(
                name = playlistName.take(60),
                sourceUrl = cleanUrl,
                channelCount = entries.size,
                lastUpdatedMs = now
            )
        )
        dao.insertChannels(entries.toEntities(playlistId))
        return Result.success(entries.size)
    }

    suspend fun importM3uContent(name: String, content: String): Result<Int> {
        val entries = M3uParser.parse(content)
        if (entries.isEmpty()) {
            return Result.failure(IllegalStateException("M3U içeriğinde geçerli bir yayın adresi bulunamadı."))
        }
        val playlistName = name.trim().ifBlank { "İçe Aktarılan M3U" }
        val now = System.currentTimeMillis()
        val playlistId = dao.insertPlaylist(
            M3uPlaylistEntity(
                name = playlistName.take(60),
                sourceUrl = null,
                channelCount = entries.size,
                lastUpdatedMs = now
            )
        )
        dao.insertChannels(entries.toEntities(playlistId))
        return Result.success(entries.size)
    }

    suspend fun refreshPlaylist(playlistId: Long): Result<Int> {
        val existing = dao.getPlaylistById(playlistId)
            ?: return Result.failure(IllegalStateException("Liste bulunamadı."))
        val url = existing.sourceUrl
            ?: return Result.failure(IllegalStateException("Dosyadan veya metinden eklenen listeler yenilenemez."))
        val raw = M3uParser.fetchFromUrl(url).getOrElse { return Result.failure(it) }
        val entries = M3uParser.parse(raw)
        if (entries.isEmpty()) {
            return Result.failure(IllegalStateException("Yenilenen listede kanal bulunamadı."))
        }
        dao.deleteChannelsForPlaylist(playlistId)
        dao.insertChannels(entries.toEntities(playlistId))
        dao.updatePlaylistMeta(playlistId, entries.size, System.currentTimeMillis())
        return Result.success(entries.size)
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deleteChannelsForPlaylist(playlistId)
        dao.deletePlaylist(playlistId)
    }

    suspend fun addManualChannel(
        name: String,
        streamUrl: String,
        type: MediaChannelType,
        groupTitle: String
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanUrl = streamUrl.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Kanal adı boş bırakılamaz."))
        }
        if (!M3uParser.isValidStreamUrl(cleanUrl)) {
            return Result.failure(IllegalArgumentException("Geçerli bir yayın adresi girin (http:// veya https://)."))
        }
        val entity = MediaChannelEntity(
            id = "manual_${UUID.randomUUID()}",
            name = cleanName.take(80),
            streamUrl = cleanUrl,
            typeName = type.name,
            groupTitle = groupTitle.trim().ifBlank { "Özel" }.take(40),
            logoUrl = "",
            playlistId = null,
            sortOrder = 0
        )
        dao.insertChannels(listOf(entity))
        return Result.success(Unit)
    }

    suspend fun deleteCustomChannel(channelId: String) {
        dao.deleteChannelById(channelId)
        dao.removeFavorite(channelId)
    }

    suspend fun toggleFavorite(channel: MediaChannel) {
        if (channel.isFavorite) {
            dao.removeFavorite(channel.id)
        } else {
            dao.addFavorite(FavoriteChannelEntity(channel.id))
        }
    }

    private fun List<ParsedM3uEntry>.toEntities(playlistId: Long): List<MediaChannelEntity> {
        return mapIndexed { idx, entry ->
            MediaChannelEntity(
                id = "pl_${playlistId}_$idx",
                name = entry.name,
                streamUrl = entry.streamUrl,
                typeName = entry.type.name,
                groupTitle = entry.groupTitle,
                logoUrl = entry.logoUrl,
                playlistId = playlistId,
                sortOrder = idx
            )
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: MediaRepository? = null

        fun getInstance(context: Context): MediaRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MediaRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
