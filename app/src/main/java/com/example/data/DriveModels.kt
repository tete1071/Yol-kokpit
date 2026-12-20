package com.example.data

import androidx.annotation.DrawableRes
import com.example.R

enum class SpeedUnit(val factorFromMps: Double, val label: String, val distanceLabel: String, val distanceFactorFromMeters: Double) {
    KMH(
        factorFromMps = 3.6,
        label = "km/s",
        distanceLabel = "km",
        distanceFactorFromMeters = 1.0 / 1000.0
    ),
    MPH(
        factorFromMps = 2.23693629,
        label = "mph",
        distanceLabel = "mil",
        distanceFactorFromMeters = 1.0 / 1609.344
    )
}

enum class GpsStatus {
    NO_PERMISSION,
    DISABLED,
    SEARCHING,
    ACTIVE
}

enum class CarConnectionStatus {
    NOT_CONNECTED,
    ANDROID_AUTO_PROJECTION,
    AUTOMOTIVE_OS
}

enum class TripState {
    IDLE,
    RUNNING,
    PAUSED
}

enum class HumorLevel(val displayName: String, val promptDescription: String) {
    FRIENDLY("Samimi", "Sıcak, neşeli, kibar ve motive edici bir yol arkadaşı gibi konuş."),
    WITTY("Esprili", "Zekice şakalar yapan, tatlı tatlı takılan komik bir co-pilot gibi konuş."),
    MASTER("Usta Şoför", "Yılların deneyimli, hafif laf sokan ama çok babacan ve güvenlikçi Türk usta şoförü gibi konuş.")
}

enum class DrivingEventType(val titleTr: String) {
    WELCOME("Hoş Geldin"),
    UPHILL_CLIMB("Yokuş Çıkışı"),
    DOWNHILL_DESCENT("Yokuş İnişi"),
    HARD_ACCELERATION("Ani Hızlanma"),
    HARD_BRAKING("Ani Fren"),
    OVER_SPEED("Hız Limiti"),
    STOP_AND_GO_TRAFFIC("Dur-Kalk Trafik"),
    CRUISING("Akıcı Sürüş"),
    TRAFFIC_CHECK("Trafik Analizi")
}

data class DrivingEvent(
    val type: DrivingEventType,
    val timestampMs: Long = System.currentTimeMillis(),
    val isManualPreview: Boolean = false
)

data class CoPilotMessage(
    val id: Long,
    val eventType: DrivingEventType,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val isError: Boolean = false
)

data class TrafficEvaluation(
    val density: String,
    val score: Int,
    val summary: String,
    val tip: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DriveTelemetry(
    val currentSpeedMps: Float = 0f,
    val maxSpeedMps: Float = 0f,
    val distanceMeters: Double = 0.0,
    val elapsedSeconds: Long = 0L,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val bearingDegrees: Float? = null,
    val compassDegrees: Float? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val slopePercent: Float = 0f,
    val accelerationMps2: Float = 0f,
    val recentStopGoCount: Int = 0,
    val gpsStatus: GpsStatus = GpsStatus.NO_PERMISSION,
    val tripState: TripState = TripState.IDLE,
    val carConnectionStatus: CarConnectionStatus = CarConnectionStatus.NOT_CONNECTED
) {
    val averageSpeedMps: Double
        get() = if (elapsedSeconds > 0L) distanceMeters / elapsedSeconds.toDouble() else 0.0

    fun formattedHeadingCardinal(): String {
        val deg = bearingDegrees?.takeIf { currentSpeedMps > 1.5f } ?: compassDegrees ?: return "--"
        val normalized = ((deg % 360f) + 360f) % 360f
        return when {
            normalized >= 337.5f || normalized < 22.5f -> "K"
            normalized < 67.5f -> "KD"
            normalized < 112.5f -> "D"
            normalized < 157.5f -> "GD"
            normalized < 202.5f -> "G"
            normalized < 247.5f -> "GB"
            normalized < 292.5f -> "B"
            else -> "KB"
        }
    }

    fun formattedHeadingDegrees(): String {
        val deg = bearingDegrees?.takeIf { currentSpeedMps > 1.5f } ?: compassDegrees ?: return "---°"
        val normalized = (((deg % 360f) + 360f) % 360f).toInt()
        return "${normalized}°"
    }
}

data class SavedShortcut(
    val id: String,
    val defaultLabel: String,
    val label: String,
    val address: String
)

data class AppSettings(
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val speedLimitValue: Int = 120,
    val hapticWarningEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val dayModeEnabled: Boolean = false,
    val driverName: String = "",
    val hasSeenWelcomePrompt: Boolean = false,
    val assistantVoiceEnabled: Boolean = true,
    val assistantCommentaryEnabled: Boolean = true,
    val humorLevel: HumorLevel = HumorLevel.WITTY,
    val homeShortcut: SavedShortcut = SavedShortcut("home", "Ev", "Ev", ""),
    val workShortcut: SavedShortcut = SavedShortcut("work", "İş", "İş", ""),
    val favoriteShortcut: SavedShortcut = SavedShortcut("favorite", "Favori", "Favori", "")
) {
    val allShortcuts: List<SavedShortcut>
        get() = listOf(homeShortcut, workShortcut, favoriteShortcut)
}

data class PoiSubQuery(
    val title: String,
    val subtitle: String,
    val query: String
)

data class PoiCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val defaultQuery: String,
    @DrawableRes val carIconRes: Int,
    val subQueries: List<PoiSubQuery>
)

object YolKokpitCatalog {
    val categories: List<PoiCategory> = listOf(
        PoiCategory(
            id = "fuel",
            title = "Akaryakıt",
            subtitle = "Benzin, dizel & LPG",
            defaultQuery = "akaryakıt istasyonu",
            carIconRes = R.drawable.ic_car_fuel,
            subQueries = listOf(
                PoiSubQuery("En Yakın Akaryakıt", "Konumunuza en yakın istasyonlar", "akaryakıt istasyonu"),
                PoiSubQuery("7/24 Açık İstasyon", "Kesintisiz hizmet veren noktalar", "7/24 benzinlik"),
                PoiSubQuery("LPG / Otogaz", "LPG dolum istasyonları", "otogaz lpg istasyonu")
            )
        ),
        PoiCategory(
            id = "ev",
            title = "Şarj İstasyonu",
            subtitle = "AC & DC hızlı şarj",
            defaultQuery = "elektrikli araç şarj istasyonu",
            carIconRes = R.drawable.ic_car_ev,
            subQueries = listOf(
                PoiSubQuery("En Yakın EV Şarj", "Tüm elektrikli şarj noktaları", "elektrikli araç şarj istasyonu"),
                PoiSubQuery("DC Hızlı Şarj", "Yüksek güçlü istasyonlar", "hızlı şarj istasyonu DC"),
                PoiSubQuery("AVM / Otopark Şarj", "Park ederken şarj imkanı", "otopark elektrikli şarj")
            )
        ),
        PoiCategory(
            id = "parking",
            title = "Otopark",
            subtitle = "Kapalı & açık park",
            defaultQuery = "otopark",
            carIconRes = R.drawable.ic_car_parking,
            subQueries = listOf(
                PoiSubQuery("En Yakın Otopark", "Çevredeki park alanları", "otopark"),
                PoiSubQuery("Kapalı Otopark", "Güvenli kapalı garajlar", "kapalı otopark"),
                PoiSubQuery("Ücretsiz Park", "Ücretsiz park cepleri", "ücretsiz otopark")
            )
        ),
        PoiCategory(
            id = "coffee",
            title = "Kafe & Mola",
            subtitle = "Kahve & dinlenme tesisi",
            defaultQuery = "kafe",
            carIconRes = R.drawable.ic_car_coffee,
            subQueries = listOf(
                PoiSubQuery("Kafe & Kahve", "Hızlı kahve molası noktaları", "kafe kahve"),
                PoiSubQuery("Dinlenme Tesisi", "Otoyol mola ve restoranlar", "dinlenme tesisi"),
                PoiSubQuery("Fırın & Pastane", "Taze kahvaltılık ve atıştırmalık", "fırın pastane")
            )
        ),
        PoiCategory(
            id = "service",
            title = "Oto Servis",
            subtitle = "Lastik, tamir & yıkama",
            defaultQuery = "oto servis",
            carIconRes = R.drawable.ic_car_service,
            subQueries = listOf(
                PoiSubQuery("Oto Tamir / Servis", "Yakındaki bakım noktaları", "oto servis tamir"),
                PoiSubQuery("Lastikçi", "Lastik değişimi ve tamiri", "lastikçi"),
                PoiSubQuery("Oto Yıkama", "Hızlı araç yıkama", "oto yıkama")
            )
        ),
        PoiCategory(
            id = "hospital",
            title = "Hastane",
            subtitle = "Acil & nöbetçi eczane",
            defaultQuery = "hastane",
            carIconRes = R.drawable.ic_car_hospital,
            subQueries = listOf(
                PoiSubQuery("En Yakın Hastane", "Acil servis ve klinikler", "hastane acil"),
                PoiSubQuery("Nöbetçi Eczane", "Açık eczaneleri bul", "eczane"),
                PoiSubQuery("Sağlık Ocağı", "Aile sağlığı merkezleri", "aile sağlığı merkezi")
            )
        )
    )
}
