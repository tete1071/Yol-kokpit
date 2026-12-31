package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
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
 * Category hub for Live TV, Radio, Favorites, and imported M3U channels on Android Auto.
 */
class CarMediaBrowserScreen(carContext: CarContext) : Screen(carContext) {

    private val repo = MediaRepository.getInstance(carContext)
    private val playerManager = YolKokpitPlayerManager.getInstance(carContext)

    private var channels: List<MediaChannel> = emptyList()
    private var playback = MediaPlaybackState()
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    repo.allChannelsFlow.collectLatest { list ->
                        channels = list
                        playerManager.updateQueue(list)
                        invalidate()
                    }
                }
                scope.launch {
                    playerManager.state.collectLatest { st ->
                        playback = st
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val current = playback.currentChannel

        if (current != null) {
            val statusIcon = if (current.type == MediaChannelType.TV) R.drawable.ic_car_tv else R.drawable.ic_car_radio
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Şimdi: ${current.name}")
                    .addText(if (playback.isPlaying) "● Canlı oynatılıyor · Açmak için dokun" else "Duraklatıldı · Devam için dokun")
                    .setImage(
                        CarIcon.Builder(IconCompat.createWithResource(carContext, statusIcon)).build(),
                        Row.IMAGE_TYPE_SMALL
                    )
                    .setOnClickListener {
                        screenManager.push(CarLiveMediaPlayerScreen(carContext))
                    }
                    .build()
            )
        }

        val tvCount = channels.count { it.type == MediaChannelType.TV }
        val radioCount = channels.count { it.type == MediaChannelType.RADIO }
        val favCount = channels.count { it.isFavorite }
        val m3uCount = channels.count { !it.isBuiltIn }

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Canlı TV")
                .addText("$tvCount kanal · Park halinde video, sürüşte ses")
                .setImage(
                    CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_tv)).build(),
                    Row.IMAGE_TYPE_SMALL
                )
                .setOnClickListener {
                    screenManager.push(CarMediaChannelListScreen(carContext, MediaFilter.TV))
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Radyo")
                .addText("$radioCount istasyon · Kesintisiz canlı yayın")
                .setImage(
                    CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_radio)).build(),
                    Row.IMAGE_TYPE_SMALL
                )
                .setOnClickListener {
                    screenManager.push(CarMediaChannelListScreen(carContext, MediaFilter.RADIO))
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Favoriler")
                .addText(if (favCount > 0) "$favCount favori kanal" else "Telefondan yıldızla")
                .setImage(
                    CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_saved)).build(),
                    Row.IMAGE_TYPE_SMALL
                )
                .setOnClickListener {
                    screenManager.push(CarMediaChannelListScreen(carContext, MediaFilter.FAVORITES))
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("M3U Kanallarım")
                .addText(if (m3uCount > 0) "$m3uCount özel kanal" else "Telefon → Medya → M3U Ekle")
                .setImage(
                    CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_menu)).build(),
                    Row.IMAGE_TYPE_SMALL
                )
                .setOnClickListener {
                    screenManager.push(CarMediaChannelListScreen(carContext, MediaFilter.M3U))
                }
                .build()
        )

        return ListTemplate.Builder()
            .setTitle("Canlı TV & Radyo")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}

class CarMediaChannelListScreen(
    carContext: CarContext,
    private val filter: MediaFilter
) : Screen(carContext) {

    private val repo = MediaRepository.getInstance(carContext)
    private val playerManager = YolKokpitPlayerManager.getInstance(carContext)

    private var allChannels: List<MediaChannel> = emptyList()
    private var activeId: String? = null
    private var pageOffset = 0
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    repo.allChannelsFlow.collectLatest { list ->
                        allChannels = list
                        playerManager.updateQueue(list)
                        invalidate()
                    }
                }
                scope.launch {
                    playerManager.state.collectLatest { st ->
                        if (activeId != st.currentChannel?.id) {
                            activeId = st.currentChannel?.id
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

    override fun onGetTemplate(): Template {
        val filtered = allChannels.filter { ch ->
            when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.TV -> ch.type == MediaChannelType.TV
                MediaFilter.RADIO -> ch.type == MediaChannelType.RADIO
                MediaFilter.FAVORITES -> ch.isFavorite
                MediaFilter.M3U -> !ch.isBuiltIn
            }
        }

        val maxAllowed = runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(6).coerceAtLeast(4)

        val safePageSize = (maxAllowed - 1).coerceAtLeast(3)
        if (pageOffset >= filtered.size) pageOffset = 0
        val page = filtered.drop(pageOffset).take(safePageSize)

        val listBuilder = ItemList.Builder()
        if (filtered.isEmpty()) {
            listBuilder.setNoItemsMessage(
                if (filter == MediaFilter.M3U) "Telefon → Medya → M3U Ekle üzerinden liste ekleyin."
                else "Bu kategoride kanal yok."
            )
        } else {
            page.forEach { ch ->
                val iconRes = if (ch.type == MediaChannelType.TV) R.drawable.ic_car_tv else R.drawable.ic_car_radio
                val isPlayingHere = ch.id == activeId
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(if (isPlayingHere) "● ${ch.name}" else ch.name)
                        .addText(ch.groupTitle.ifBlank { ch.type.labelTr })
                        .setImage(
                            CarIcon.Builder(IconCompat.createWithResource(carContext, iconRes)).build(),
                            Row.IMAGE_TYPE_SMALL
                        )
                        .setOnClickListener {
                            playerManager.playChannel(ch, allChannels)
                            screenManager.push(CarLiveMediaPlayerScreen(carContext))
                        }
                        .build()
                )
            }
            if (filtered.size > safePageSize) {
                val hasMore = pageOffset + safePageSize < filtered.size
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(if (hasMore) "Sonraki Kanallar →" else "← Başa Dön")
                        .addText("${pageOffset + 1}-${(pageOffset + page.size)} / ${filtered.size}")
                        .setOnClickListener {
                            pageOffset = if (hasMore) pageOffset + safePageSize else 0
                            invalidate()
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setTitle(filter.labelTr)
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
