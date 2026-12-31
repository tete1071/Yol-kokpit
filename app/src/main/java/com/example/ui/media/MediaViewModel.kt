package com.example.ui.media

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.media.M3uPlaylistSummary
import com.example.media.MediaChannel
import com.example.media.MediaChannelType
import com.example.media.MediaFilter
import com.example.media.MediaPlaybackState
import com.example.media.MediaRepository
import com.example.media.YolKokpitPlayerManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MediaUiState(
    val allChannels: List<MediaChannel> = emptyList(),
    val playlists: List<M3uPlaylistSummary> = emptyList(),
    val playback: MediaPlaybackState = MediaPlaybackState(),
    val filter: MediaFilter = MediaFilter.ALL,
    val searchQuery: String = "",
    val isImporting: Boolean = false
) {
    val filteredChannels: List<MediaChannel>
        get() {
            val q = searchQuery.trim().lowercase()
            return allChannels.filter { ch ->
                val matchesFilter = when (filter) {
                    MediaFilter.ALL -> true
                    MediaFilter.TV -> ch.type == MediaChannelType.TV
                    MediaFilter.RADIO -> ch.type == MediaChannelType.RADIO
                    MediaFilter.FAVORITES -> ch.isFavorite
                    MediaFilter.M3U -> !ch.isBuiltIn
                }
                val matchesQuery = q.isEmpty() ||
                    ch.name.lowercase().contains(q) ||
                    ch.groupTitle.lowercase().contains(q)
                matchesFilter && matchesQuery
            }
        }
}

class MediaViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = MediaRepository.getInstance(application)
    val playerManager = YolKokpitPlayerManager.getInstance(application)

    private val filterFlow = MutableStateFlow(MediaFilter.ALL)
    private val searchFlow = MutableStateFlow("")
    private val importingFlow = MutableStateFlow(false)

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    val uiState: StateFlow<MediaUiState> = combine(
        repo.allChannelsFlow,
        repo.playlistsFlow,
        playerManager.state,
        filterFlow,
        searchFlow,
        importingFlow
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val channels = args[0] as List<MediaChannel>
        @Suppress("UNCHECKED_CAST")
        val playlists = args[1] as List<M3uPlaylistSummary>
        val playback = args[2] as MediaPlaybackState
        val filter = args[3] as MediaFilter
        val query = args[4] as String
        val importing = args[5] as Boolean
        MediaUiState(
            allChannels = channels,
            playlists = playlists,
            playback = playback,
            filter = filter,
            searchQuery = query,
            isImporting = importing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = MediaUiState()
    )

    init {
        viewModelScope.launch {
            repo.allChannelsFlow.collect { list ->
                playerManager.updateQueue(list)
            }
        }
    }

    fun setFilter(filter: MediaFilter) {
        filterFlow.value = filter
    }

    fun setSearchQuery(query: String) {
        searchFlow.value = query
    }

    fun playChannel(channel: MediaChannel) {
        val queue = uiState.value.allChannels.ifEmpty { listOf(channel) }
        playerManager.playChannel(channel, queue)
    }

    fun togglePlayPause() = playerManager.togglePlayPause()
    fun playNext() = playerManager.playNext()
    fun playPrevious() = playerManager.playPrevious()
    fun stopPlayback() = playerManager.stopPlayback()
    fun toggleMute() = playerManager.toggleMute()
    fun retryCurrent() = playerManager.retryCurrent()

    fun toggleFavorite(channel: MediaChannel) {
        viewModelScope.launch {
            repo.toggleFavorite(channel)
        }
    }

    fun importM3uUrl(name: String, url: String, onDone: (Boolean) -> Unit) {
        if (importingFlow.value) return
        viewModelScope.launch {
            importingFlow.value = true
            val result = repo.importM3uFromUrl(name, url)
            importingFlow.value = false
            result.onSuccess { count ->
                filterFlow.value = MediaFilter.M3U
                _toastEvents.tryEmit("$count kanal eklendi!")
                onDone(true)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "M3U listesi eklenemedi.")
                onDone(false)
            }
        }
    }

    fun importM3uContent(name: String, content: String, onDone: (Boolean) -> Unit) {
        if (importingFlow.value) return
        viewModelScope.launch {
            importingFlow.value = true
            val result = repo.importM3uContent(name, content)
            importingFlow.value = false
            result.onSuccess { count ->
                filterFlow.value = MediaFilter.M3U
                _toastEvents.tryEmit("$count kanal eklendi!")
                onDone(true)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "M3U içeriği okunamadı.")
                onDone(false)
            }
        }
    }

    fun addManualChannel(
        name: String,
        streamUrl: String,
        type: MediaChannelType,
        groupTitle: String,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val result = repo.addManualChannel(name, streamUrl, type, groupTitle)
            result.onSuccess {
                filterFlow.value = MediaFilter.M3U
                _toastEvents.tryEmit("Kanal eklendi!")
                onDone(true)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Kanal eklenemedi.")
                onDone(false)
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        if (importingFlow.value) return
        viewModelScope.launch {
            importingFlow.value = true
            val result = repo.refreshPlaylist(playlistId)
            importingFlow.value = false
            result.onSuccess { count ->
                _toastEvents.tryEmit("Liste güncellendi: $count kanal")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Liste yenilenemedi.")
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repo.deletePlaylist(playlistId)
            _toastEvents.tryEmit("M3U listesi silindi")
        }
    }

    fun deleteCustomChannel(channelId: String) {
        viewModelScope.launch {
            repo.deleteCustomChannel(channelId)
            _toastEvents.tryEmit("Kanal silindi")
        }
    }
}
