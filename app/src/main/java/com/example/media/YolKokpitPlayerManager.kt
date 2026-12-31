package com.example.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

private const val TAG = "YolKokpitPlayer"

data class MediaPlaybackState(
    val currentChannel: MediaChannel? = null,
    val queue: List<MediaChannel> = DefaultMediaCatalog.builtInChannels,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val hasVideoTrack: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioOnlyOverride: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class YolKokpitPlayerManager private constructor(private val appContext: Context) {

    private val _state = MutableStateFlow(MediaPlaybackState())
    val state: StateFlow<MediaPlaybackState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    private var surfaceOwner: String? = null
    private var playerViewOwner: String? = null
    private var currentPlayerView: PlayerView? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val hasVideo = videoSize.width > 0 && videoSize.height > 0
            _state.update {
                it.copy(
                    hasVideoTrack = hasVideo,
                    videoWidth = videoSize.width,
                    videoHeight = videoSize.height
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Playback error: ${error.errorCodeName}", error)
            val httpCause = findHttpStatusException(error)
            val msg = when {
                httpCause != null && (httpCause.responseCode == 403 || httpCause.responseCode == 404) ->
                    "Yayın adresi açılamadı (HTTP ${httpCause.responseCode}). Başka kanal seçin."
                httpCause != null ->
                    "Yayın sunucusu yanıt vermedi (HTTP ${httpCause.responseCode})."
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Bağlantı kurulamadı. İnternet bağlantınızı kontrol edin."
                error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Yayın sunucusu yanıt vermedi veya kanal şu an kapalı."
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                    "Yayın formatı desteklenmiyor."
                else -> "Yayın açılamadı (${error.errorCodeName}). Yeniden deneyin."
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = msg
                )
            }
        }
    }

    private fun findHttpStatusException(error: Throwable?): HttpDataSource.InvalidResponseCodeException? {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is HttpDataSource.InvalidResponseCodeException) return cur
            cur = cur.cause
            depth++
        }
        return null
    }

    fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        synchronized(this) {
            exoPlayer?.let { return it }
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Linux; Android 14) YolKokpit/13.0 Media3/1.6.1")
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12_000)
                .setReadTimeoutMs(18_000)

            val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
                .setDataSourceFactory(httpFactory)

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val created = ExoPlayer.Builder(appContext)
                .setLooper(Looper.getMainLooper())
                .setMediaSourceFactory(mediaSourceFactory)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
            created.addListener(playerListener)
            created.volume = if (_state.value.isMuted) 0f else 1f
            exoPlayer = created
            return created
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun playChannel(channel: MediaChannel, queue: List<MediaChannel> = _state.value.queue) {
        val baseQueue = queue.ifEmpty { DefaultMediaCatalog.builtInChannels }
        val effectiveQueue = if (baseQueue.any { it.id == channel.id }) baseQueue else (baseQueue + channel)

        _state.update {
            it.copy(
                currentChannel = channel,
                queue = effectiveQueue,
                isBuffering = true,
                errorMessage = null,
                hasVideoTrack = false,
                audioOnlyOverride = false
            )
        }

        runOnMain {
            val player = ensurePlayer()
            val mediaItem = buildMediaItem(channel)
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true
            player.play()
            startMediaServiceIfNeeded()
        }
    }

    fun togglePlayPause() {
        runOnMain {
            val player = exoPlayer
            if (player == null) {
                _state.value.currentChannel?.let { playChannel(it) }
                return@runOnMain
            }
            if (player.isPlaying) {
                player.pause()
            } else if (player.playbackState == Player.STATE_IDLE || _state.value.errorMessage != null) {
                _state.value.currentChannel?.let { playChannel(it) }
            } else {
                player.play()
            }
        }
    }

    fun retryCurrent() {
        _state.value.currentChannel?.let { playChannel(it, _state.value.queue) }
    }

    fun stopPlayback() {
        runOnMain {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    hasVideoTrack = false,
                    errorMessage = null
                )
            }
            runCatching {
                appContext.stopService(Intent(appContext, YolKokpitMediaService::class.java))
            }
        }
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        runOnMain {
            exoPlayer?.volume = if (next) 0f else 1f
        }
        _state.update { it.copy(isMuted = next) }
    }

    fun setAudioOnlyOverride(audioOnly: Boolean) {
        _state.update { it.copy(audioOnlyOverride = audioOnly) }
        if (audioOnly) {
            runOnMain { clearVideoSurfaceInternal() }
        }
    }

    fun playNext() {
        val current = _state.value.currentChannel ?: _state.value.queue.firstOrNull() ?: return
        val list = _state.value.queue.filter { it.type == current.type }.ifEmpty { _state.value.queue }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == current.id }
        val next = list[(idx + 1).mod(list.size)]
        playChannel(next, _state.value.queue)
    }

    fun playPrevious() {
        val current = _state.value.currentChannel ?: _state.value.queue.firstOrNull() ?: return
        val list = _state.value.queue.filter { it.type == current.type }.ifEmpty { _state.value.queue }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == current.id }
        val prev = list[(idx - 1).mod(list.size)]
        playChannel(prev, _state.value.queue)
    }

    fun updateQueue(channels: List<MediaChannel>) {
        if (channels.isEmpty()) return
        _state.update { state ->
            val refreshedCurrent = state.currentChannel?.let { cur ->
                channels.firstOrNull { it.id == cur.id } ?: cur
            }
            state.copy(
                queue = channels,
                currentChannel = refreshedCurrent
            )
        }
    }

    fun attachVideoSurface(owner: String, surface: Surface) {
        runOnMain {
            val player = ensurePlayer()
            if (currentPlayerView != null) {
                currentPlayerView?.player = null
                currentPlayerView = null
                playerViewOwner = null
            }
            surfaceOwner = owner
            runCatching { player.setVideoSurface(surface) }
        }
    }

    fun detachVideoSurface(owner: String) {
        runOnMain {
            if (surfaceOwner == owner) {
                surfaceOwner = null
                runCatching { exoPlayer?.clearVideoSurface() }
            }
        }
    }

    private fun clearVideoSurfaceInternal() {
        if (surfaceOwner != null) {
            runCatching { exoPlayer?.clearVideoSurface() }
        }
    }

    fun attachPlayerView(owner: String, view: PlayerView) {
        runOnMain {
            val player = ensurePlayer()
            if (surfaceOwner != null) {
                surfaceOwner = null
                runCatching { player.clearVideoSurface() }
            }
            if (currentPlayerView != null && currentPlayerView !== view) {
                currentPlayerView?.player = null
            }
            playerViewOwner = owner
            currentPlayerView = view
            view.player = player
        }
    }

    fun detachPlayerView(owner: String, view: PlayerView) {
        runOnMain {
            if (playerViewOwner == owner || currentPlayerView === view) {
                view.player = null
                currentPlayerView = null
                playerViewOwner = null
            }
        }
    }

    private fun buildMediaItem(channel: MediaChannel): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setArtist(channel.groupTitle.ifBlank { channel.type.labelTr })
            .setSubtitle(channel.type.labelTr)
            .build()

        val builder = MediaItem.Builder()
            .setMediaId(channel.id)
            .setUri(Uri.parse(channel.streamUrl))
            .setMediaMetadata(metadata)

        val lowerUrl = channel.streamUrl.lowercase(Locale.ROOT)
        val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
        if (cleanPath.endsWith(".m3u8")) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private fun startMediaServiceIfNeeded() {
        runCatching {
            val intent = Intent(appContext, YolKokpitMediaService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }.onFailure {
            Log.w(TAG, "Unable to start foreground media service, trying normal startService", it)
            runCatching { appContext.startService(Intent(appContext, YolKokpitMediaService::class.java)) }
        }
    }

    fun release() {
        runOnMain {
            currentPlayerView?.player = null
            currentPlayerView = null
            playerViewOwner = null
            surfaceOwner = null
            exoPlayer?.removeListener(playerListener)
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: YolKokpitPlayerManager? = null

        fun getInstance(context: Context): YolKokpitPlayerManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: YolKokpitPlayerManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
