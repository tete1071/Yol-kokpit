package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Zero-key real weather fetcher powered by Open-Meteo (open-meteo.com).
 * Caches responses for 15 minutes or until the vehicle moves > 5 km.
 */
object WeatherRepository {

    private const val CACHE_TTL_MS = 15 * 60 * 1000L
    private const val MIN_MOVE_DEG = 0.045 // ~5 km

    @Volatile
    private var lastSnapshot: WeatherSnapshot? = null
    @Volatile
    private var lastLat: Double = Double.NaN
    @Volatile
    private var lastLng: Double = Double.NaN
    @Volatile
    private var lastFetchAttemptMs: Long = 0L

    fun cached(): WeatherSnapshot? = lastSnapshot

    suspend fun fetchIfNeeded(lat: Double, lng: Double): WeatherSnapshot? {
        val now = System.currentTimeMillis()
        val snap = lastSnapshot
        val movedLittle = !lastLat.isNaN() && !lastLng.isNaN() &&
            abs(lat - lastLat) < MIN_MOVE_DEG && abs(lng - lastLng) < MIN_MOVE_DEG
        if (snap != null && movedLittle && (now - snap.updatedAtMs) < CACHE_TTL_MS) {
            return snap
        }
        // Throttle retries to at most once every 2 minutes on poor signal
        if (now - lastFetchAttemptMs < 120_000L && movedLittle) {
            return snap
        }
        lastFetchAttemptMs = now

        return withContext(Dispatchers.IO) {
            runCatching {
                val urlStr = String.format(
                    java.util.Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&timezone=auto",
                    lat,
                    lng
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "YolKokpit/5.0")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val current = JSONObject(body).optJSONObject("current") ?: return@withContext snap
                        val temp = current.optDouble("temperature_2m", Double.NaN)
                        val code = current.optInt("weather_code", -1)
                        if (!temp.isNaN()) {
                            val fresh = WeatherSnapshot(
                                tempC = temp.toFloat(),
                                weatherCode = code,
                                conditionTr = weatherCodeToTurkish(code),
                                updatedAtMs = now
                            )
                            lastSnapshot = fresh
                            lastLat = lat
                            lastLng = lng
                            return@withContext fresh
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                snap
            }.getOrDefault(snap)
        }
    }

    private fun weatherCodeToTurkish(code: Int): String = when (code) {
        0 -> "Açık"
        1 -> "Az Bulutlu"
        2 -> "Parçalı Bulutlu"
        3 -> "Kapalı"
        45, 48 -> "Sisli"
        51, 53, 55, 56, 57 -> "Çiseleme"
        61, 63, 65, 66, 67 -> "Yağmurlu"
        71, 73, 75, 77 -> "Karlı"
        80, 81, 82 -> "Sağanak"
        85, 86 -> "Kar Sağanağı"
        95, 96, 99 -> "Fırtınalı"
        else -> "Hava"
    }
}
