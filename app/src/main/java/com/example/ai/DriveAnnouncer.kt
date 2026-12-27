package com.example.ai

import android.content.Context
import com.example.data.DriveTelemetry
import com.example.data.DrivingEventType
import com.example.data.NavigationHelper
import com.example.data.SpeedUnit
import com.example.data.WeatherSnapshot
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Local, deterministic Turkish voice announcer powered by Android TextToSpeech.
 * Zero network AI, zero microphone permission — announces greeting, farewell,
 * and real-time road, car, and weather updates reliably.
 */
class DriveAnnouncer private constructor(context: Context) {

    val ttsManager = VoiceAssistantManager(context.applicationContext)
    val isSpeaking: StateFlow<Boolean> = ttsManager.isSpeaking

    @Volatile
    private var lastWelcomeMs: Long = 0L

    @Volatile
    private var lastWeatherAlertKey: String? = null

    @Volatile
    private var lastWeatherAlertMs: Long = 0L

    fun shouldAnnounceWelcome(cooldownMs: Long = WELCOME_COOLDOWN_MS): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastWelcomeMs < cooldownMs) return false
        lastWelcomeMs = now
        return true
    }

    fun markWelcomeAnnounced() {
        lastWelcomeMs = System.currentTimeMillis()
    }

    fun speak(text: String) {
        ttsManager.speak(text)
    }

    fun speakIfEnabled(text: String, voiceEnabled: Boolean) {
        if (voiceEnabled && text.isNotBlank()) {
            ttsManager.speak(text)
        }
    }

    fun stop() {
        ttsManager.stop()
    }

    fun buildWelcomeMessage(
        driverName: String,
        weather: WeatherSnapshot?,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val greeting = when (hourOfDay) {
            in 5..10 -> "Günaydın"
            in 11..16 -> "İyi günler"
            in 17..21 -> "İyi akşamlar"
            else -> "İyi geceler"
        }
        val namePart = driverName.trim().takeIf { it.isNotEmpty() }?.let { " $it" }.orEmpty()
        val weatherPart = weather?.let { w ->
            val temp = w.tempC.toInt()
            when (w.weatherCode) {
                95, 96, 99 -> " Hava fırtınalı, $temp derece. Dikkatli sürün."
                71, 73, 75, 77, 85, 86 -> " Dışarısı karlı, $temp derece. Yolda kayganlığa dikkat edin."
                45, 48 -> " Hava sisli, $temp derece. Görüş mesafesine dikkat edin."
                51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 ->
                    " Hava yağışlı, $temp derece. Takip mesafesini koruyun."
                else -> if (w.tempC <= 3f) {
                    " Hava $temp derece. Buzlanma riskine dikkat edin."
                } else {
                    " Hava ${w.conditionTr.lowercase(Locale("tr", "TR"))}, $temp derece."
                }
            }
        }.orEmpty()
        return "$greeting$namePart.$weatherPart İyi yolculuklar!"
    }

    fun buildFarewellMessage(
        driverName: String,
        distanceMeters: Double,
        elapsedSeconds: Long,
        unit: SpeedUnit
    ): String {
        val namePart = driverName.trim().takeIf { it.isNotEmpty() }?.let { " $it" }.orEmpty()
        val hasTripSummary = distanceMeters >= 50.0 || elapsedSeconds >= 30L
        return if (hasTripSummary) {
            val dist = NavigationHelper.formatDistance(distanceMeters, unit)
            val dur = NavigationHelper.formatDurationMinutesTr(elapsedSeconds)
            "Yolculuğunuz kaydedildi$namePart. Toplam $dist ve $dur yol yaptınız. İyi günler!"
        } else {
            "Görüşmek üzere$namePart. İyi günler!"
        }
    }

    fun buildEventMessage(
        type: DrivingEventType,
        driverName: String,
        telemetry: DriveTelemetry,
        unit: SpeedUnit,
        speedLimit: Int
    ): String {
        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val unitWord = if (unit == SpeedUnit.KMH) "kilometre" else "mil"
        val slopeAbs = abs(telemetry.slopePercent)
        val slopeText = String.format(Locale("tr", "TR"), "%.0f", slopeAbs)
        return when (type) {
            DrivingEventType.WELCOME -> buildWelcomeMessage(driverName, telemetry.weather)
            DrivingEventType.FAREWELL -> buildFarewellMessage(
                driverName = driverName,
                distanceMeters = telemetry.distanceMeters,
                elapsedSeconds = telemetry.elapsedSeconds,
                unit = unit
            )
            DrivingEventType.UPHILL_CLIMB ->
                if (slopeAbs >= 1f) {
                    "Yokuş çıkışı başladı, eğim yüzde $slopeText. Sabit gazla ilerleyebilirsiniz."
                } else {
                    "Yokuş çıkışı algılandı. Sabit gazla ilerleyebilirsiniz."
                }
            DrivingEventType.DOWNHILL_DESCENT ->
                if (slopeAbs >= 1f) {
                    "Yokuş inişi başladı, eğim yüzde $slopeText. Motor freni kullanmanız önerilir."
                } else {
                    "Yokuş inişi algılandı. Motor freni kullanmanız önerilir."
                }
            DrivingEventType.HARD_ACCELERATION ->
                "Ani hızlanma algılandı. Daha yumuşak kalkış yakıt tasarrufu sağlar."
            DrivingEventType.HARD_BRAKING ->
                "Ani fren algılandı. Lütfen takip mesafesini koruyun."
            DrivingEventType.OVER_SPEED ->
                "Hız sınırını aştınız. Şu anki hızınız $speedInt, limit $speedLimit $unitWord."
            DrivingEventType.STOP_AND_GO_TRAFFIC ->
                "Dur-kalk trafik algılandı. Sabırlı ve güvenli mesafede ilerleyin."
            DrivingEventType.CRUISING ->
                "Sürüş akıcı ilerliyor. Hızınız $speedInt $unitWord."
            DrivingEventType.WEATHER_ALERT ->
                buildWeatherAlertMessage(telemetry.weather)
                    ?: "Hava durumu güncellendi."
            DrivingEventType.BREAK_REMINDER ->
                "Yaklaşık doksan dakikadır aralıksız sürüyorsunuz. Kısa bir mola vermeniz iyi olur."
            DrivingEventType.TRAFFIC_CHECK ->
                if (telemetry.recentStopGoCount >= 3) {
                    "Trafik yoğun, son dakikalarda ${telemetry.recentStopGoCount} kez dur-kalk algılandı."
                } else {
                    "Trafik akıcı görünüyor. Güvenli sürüşler."
                }
            DrivingEventType.VOICE_CHAT ->
                "Sürüş durumunuz takip ediliyor."
        }
    }

    fun checkWeatherAlert(weather: WeatherSnapshot?): String? {
        if (weather == null) return null
        val key = weatherAlertKey(weather) ?: return null
        val now = System.currentTimeMillis()
        if (key == lastWeatherAlertKey && now - lastWeatherAlertMs < WEATHER_COOLDOWN_MS) {
            return null
        }
        lastWeatherAlertKey = key
        lastWeatherAlertMs = now
        return buildWeatherAlertMessage(weather)
    }

    private fun weatherAlertKey(w: WeatherSnapshot): String? = when {
        w.weatherCode in listOf(95, 96, 99) -> "storm"
        w.weatherCode in listOf(71, 73, 75, 77, 85, 86) -> "snow"
        w.weatherCode in listOf(45, 48) -> "fog"
        w.weatherCode in listOf(80, 81, 82) -> "heavy_rain"
        w.weatherCode in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67) -> "rain"
        w.tempC <= 3f -> "freeze"
        else -> null
    }

    fun buildWeatherAlertMessage(weather: WeatherSnapshot?): String? {
        if (weather == null) return null
        val temp = weather.tempC.toInt()
        return when {
            weather.weatherCode in listOf(95, 96, 99) ->
                "Hava uyarısı: Fırtına etkili, $temp derece. Hızınızı düşürün ve dikkatli sürün."
            weather.weatherCode in listOf(71, 73, 75, 77, 85, 86) ->
                "Hava uyarısı: Kar yağışı var, $temp derece. Zemin kaygan olabilir."
            weather.weatherCode in listOf(45, 48) ->
                "Hava uyarısı: Sisli hava, $temp derece. Görüş mesafesi düşebilir, farlarınızı kontrol edin."
            weather.weatherCode in listOf(80, 81, 82) ->
                "Hava uyarısı: Sağanak yağış var, $temp derece. Takip mesafesini artırın."
            weather.weatherCode in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67) ->
                "Hava uyarısı: Yağışlı hava, $temp derece. Kaygan yola karşı dikkatli olun."
            weather.tempC <= 3f ->
                "Hava uyarısı: Sıcaklık $temp derece. Gizli buzlanmaya karşı dikkatli olun."
            else -> null
        }
    }

    companion object {
        private const val WELCOME_COOLDOWN_MS = 2 * 60 * 1000L
        private const val WEATHER_COOLDOWN_MS = 20 * 60 * 1000L

        @Volatile
        private var INSTANCE: DriveAnnouncer? = null

        fun getInstance(context: Context): DriveAnnouncer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: DriveAnnouncer(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
