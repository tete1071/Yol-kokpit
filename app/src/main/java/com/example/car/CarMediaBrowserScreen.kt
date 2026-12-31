package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.media.DefaultMediaCatalog
import com.example.media.MediaChannel
import com.example.media.MediaChannelType
import com.example.media.MediaFilter
import com.example.media.MediaPlaybackState
import com.example.media.MediaRepository
import com.example.media.YolKokpitPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Single-screen Live TV, Radio, and M3U browser for Android Auto.
 * Switching between TV, Radio, and M3U updates this screen in-place so the driver
 * reaches playback in 1 tap without hitting Android Auto's 5-screen template limit.
 */
class CarMediaBrowserScreen(
    carContext: CarContext,
    initialFilter: MediaFilter = MediaFilter.TV
) : Screen(carContext) {

    private val repo = MediaRepository.getInstance(carContext)
    private val playerManager = YolKokpitPlayerManager.getInstance(carContext)

    private var channels: List<MediaChannel> = DefaultMediaCatalog.builtInChannels
    private var playback: MediaPlaybackState = playerManager.state.value
    private var activeFilter: MediaFilter = initialFilter
    private var pageOffset = 0
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    repo.allChannelsFlow.collectLatest { list ->
                        if (list.isNotEmpty()) {
                            channels = list
                            playerManager.updateQueue(list)
                            invalidate()
                        }
                    }
                }
                scope.launch {
                    playerManager.state.collectLatest { st ->
                        val changed = playback.currentChannel?.id != st.currentChannel?.id ||
                            playback.isPlaying != st.isPlaying
                        playback = st
                        if (changed) {
                            invalidate()
                        }
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    private fun switchFilter(next: MediaFilter) {
        activeFilter = next
        pageOffset = 0
        CarToast.makeText(carContext, next.labelTr, CarToast.LENGTH_SHORT).show()
        invalidate()
    }

    override fun onGetTemplate(): Template {
        val maxAllowed = runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(6).coerceAtLeast(4)

        val listBuilder = ItemList.Builder()
        var usedSlots = 0

        val current = playback.currentChannel
        if (current != null && usedSlots < maxAllowed - 2) {
            val statusBadge = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(
                        carContext,
                        if (current.type == MediaChannelType.TV) R.drawable.ic_car_tv else R.drawable.ic_car_radio,
                        if (playback.isPlaying) "#2EE59D" else "#FFB020"
                    )
                )
            ).build()
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Şimdi: ${current.name}")
                    .addText(if (playback.isPlaying) "● Canlı oynatılıyor · Ekranı aç" else "Duraklatıldı · Ekranı aç")
                    .setImage(statusBadge, Row.IMAGE_TYPE_LARGE)
                    .setOnClickListener {
                        screenManager.push(CarLiveMediaPlayerScreen(carContext))
                    }
                    .build()
            )
            usedSlots++
        }

        val m3uCount = channels.count { !it.isBuiltIn }
        val filtered = channels.filter { ch ->
            when (activeFilter) {
                MediaFilter.ALL -> true
                MediaFilter.TV -> ch.type == MediaChannelType.TV
                MediaFilter.RADIO -> ch.type == MediaChannelType.RADIO
                MediaFilter.FAVORITES -> ch.isFavorite
                MediaFilter.M3U -> !ch.isBuiltIn
            }
        }

        val reserveM3uRow = activeFilter != MediaFilter.M3U && m3uCount > 0 && (maxAllowed - usedSlots) >= 3
        val remaining = (maxAllowed - usedSlots - if (reserveM3uRow) 1 else 0).coerceAtLeast(2)
        val needPager = filtered.size > remaining
        val pageSize = (remaining - if (needPager) 1 else 0).coerceAtLeast(1)

        if (pageOffset >= filtered.size) pageOffset = 0
        val page = filtered.drop(pageOffset).take(pageSize)

        if (filtered.isEmpty()) {
            listBuilder.setNoItemsMessage(
                when (activeFilter) {
                    MediaFilter.M3U -> "M3U listesi yok. Telefondan ekleyin veya TV simgesine dokunun."
                    MediaFilter.FAVORITES -> "Favori kanal eklemek için telefondan yıldızlayın."
                    else -> "Bu kategoride kanal bulunamadı."
                }
            )
        } else {
            val tvBadge = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(carContext, R.drawable.ic_car_tv, "#FF4D5E")
                )
            ).build()
            val radioBadge = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(carContext, R.drawable.ic_car_radio, "#00D4FF")
                )
            ).build()
            val activeBadge = CarIcon.Builder(
                IconCompat.createWithBitmap(
                    GaugeBitmapRenderer.renderRowIconBadge(
                        carContext,
                        if (activeFilter == MediaFilter.RADIO) R.drawable.ic_car_radio else R.drawable.ic_car_tv,
                        "#2EE59D"
                    )
                )
            ).build()

            page.forEach { ch ->
                val isPlayingHere = ch.id == current?.id
                val badge = when {
                    isPlayingHere -> activeBadge
                    ch.type == MediaChannelType.TV -> tvBadge
                    else -> radioBadge
                }
                val subtitle = buildString {
                    append(ch.groupTitle.ifBlank { ch.type.labelTr })
                    if (ch.type == MediaChannelType.TV) {
                        append(" · Park halinde video")
                    }
                }
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(if (isPlayingHere) "● ${ch.name}" else ch.name)
                        .addText(subtitle)
                        .setImage(badge, Row.IMAGE_TYPE_LARGE)
                        .setOnClickListener {
                            playerManager.playChannel(ch, channels)
                            screenManager.push(CarLiveMediaPlayerScreen(carContext))
                        }
                        .build()
                )
            }

            if (needPager) {
                val hasMore = pageOffset + pageSize < filtered.size
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(if (hasMore) "Sonraki Kanallar →" else "← Başa Dön")
                        .addText("${pageOffset + 1}-${pageOffset + page.size} / ${filtered.size}")
                        .setOnClickListener {
                            pageOffset = if (hasMore) pageOffset + pageSize else 0
                            invalidate()
                        }
                        .build()
                )
            }

            if (reserveM3uRow) {
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("M3U Kanallarım ($m3uCount)")
                        .addText("Eklenen özel listeler")
                        .setOnClickListener { switchFilter(MediaFilter.M3U) }
                        .build()
                )
            }
        }

        // Max 2 actions on ListTemplate ActionStrip for strict Android Auto compatibility
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_tv)
                        ).build()
                    )
                    .setOnClickListener {
                        switchFilter(if (activeFilter == MediaFilter.TV) MediaFilter.M3U else MediaFilter.TV)
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_car_radio)
                        ).build()
                    )
                    .setOnClickListener {
                        switchFilter(MediaFilter.RADIO)
                    }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setTitle(activeFilter.labelTr)
            .setHeaderAction(Action.BACK)
            .setActionStrip(actionStrip)
            .setSingleList(listBuilder.build())
            .build()
    }
}
