package com.example.media

enum class MediaChannelType(val labelTr: String) {
    TV("Canlı TV"),
    RADIO("Radyo")
}

enum class MediaFilter(val labelTr: String) {
    ALL("Tümü"),
    TV("Canlı TV"),
    RADIO("Radyo"),
    FAVORITES("Favoriler"),
    M3U("M3U")
}

data class MediaChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val type: MediaChannelType,
    val groupTitle: String = "",
    val logoUrl: String = "",
    val playlistId: Long? = null,
    val isBuiltIn: Boolean = false,
    val isFavorite: Boolean = false
)

data class M3uPlaylistSummary(
    val id: Long,
    val name: String,
    val sourceUrl: String?,
    val channelCount: Int,
    val lastUpdatedMs: Long
)

object DefaultMediaCatalog {
    val builtInChannels: List<MediaChannel> = listOf(
        // Official public Turkish Live TV HLS streams
        MediaChannel(
            id = "builtin_trt1",
            name = "TRT 1",
            streamUrl = "https://tv-trt1.medya.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Ulusal",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_trthaber",
            name = "TRT Haber",
            streamUrl = "https://tv-trthaber.medya.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Haber",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_trtspor",
            name = "TRT Spor",
            streamUrl = "https://tv-trtspor1.medya.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Spor",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_trtbelgesel",
            name = "TRT Belgesel",
            streamUrl = "https://tv-trtbelgesel-dai.medya.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Belgesel",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_trtmuzik",
            name = "TRT Müzik",
            streamUrl = "https://tv-trtmuzik.medya.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Müzik",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_trtworld",
            name = "TRT World",
            streamUrl = "https://tv-trtworld.live.trt.com.tr/master.m3u8",
            type = MediaChannelType.TV,
            groupTitle = "Haber",
            isBuiltIn = true
        ),

        // HTTPS Turkish Radio streams
        MediaChannel(
            id = "builtin_powerfm",
            name = "Power FM",
            streamUrl = "https://powerfm.listenpowerapp.com/powerfm/mpeg/icecast.audio",
            type = MediaChannelType.RADIO,
            groupTitle = "Yabancı Pop",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_metrofm",
            name = "Metro FM",
            streamUrl = "https://playerservices.streamtheworld.com/api/livestream-redirect/METRO_FM.mp3",
            type = MediaChannelType.RADIO,
            groupTitle = "Yabancı Pop",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_superfm",
            name = "Süper FM",
            streamUrl = "https://playerservices.streamtheworld.com/api/livestream-redirect/SUPER_FM.mp3",
            type = MediaChannelType.RADIO,
            groupTitle = "Türkçe Pop",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_joyturk",
            name = "JoyTürk",
            streamUrl = "https://playerservices.streamtheworld.com/api/livestream-redirect/JOY_TURK.mp3",
            type = MediaChannelType.RADIO,
            groupTitle = "Türkçe Slow",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_slowturk",
            name = "Slow Türk",
            streamUrl = "https://radyo.duhnet.tv/slowturk",
            type = MediaChannelType.RADIO,
            groupTitle = "Türkçe Slow",
            isBuiltIn = true
        ),
        MediaChannel(
            id = "builtin_virgin",
            name = "Virgin Radio",
            streamUrl = "https://playerservices.streamtheworld.com/api/livestream-redirect/VIRGIN_RADIO.mp3",
            type = MediaChannelType.RADIO,
            groupTitle = "Yabancı Pop",
            isBuiltIn = true
        )
    )
}
