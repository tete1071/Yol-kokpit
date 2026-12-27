package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

data class MapTileKey(val z: Int, val x: Int, val y: Int) {
    val cacheKey: String get() = "${z}_${x}_${y}"
}

data class MapViewport(
    val zoom: Int,
    val centerWorldX: Double,
    val centerWorldY: Double,
    val tileSizePx: Double = 256.0
) {
    fun projectToScreen(lat: Double, lng: Double, widthPx: Float, heightPx: Float): Pair<Float, Float> {
        val scale = (1 shl zoom) * tileSizePx
        val wx = MapTileCache.lngToNormX(lng) * scale
        val wy = MapTileCache.latToNormY(lat) * scale
        val sx = (widthPx / 2.0 + (wx - centerWorldX)).toFloat()
        val sy = (heightPx / 2.0 + (wy - centerWorldY)).toFloat()
        return sx to sy
    }

    fun visibleTiles(widthPx: Float, heightPx: Float): List<Triple<MapTileKey, Float, Float>> {
        val maxIndex = (1 shl zoom) - 1
        val minWorldX = centerWorldX - widthPx / 2.0
        val maxWorldX = centerWorldX + widthPx / 2.0
        val minWorldY = centerWorldY - heightPx / 2.0
        val maxWorldY = centerWorldY + heightPx / 2.0

        val startTx = floor(minWorldX / tileSizePx).toInt()
        val endTx = floor(maxWorldX / tileSizePx).toInt()
        val startTy = floor(minWorldY / tileSizePx).toInt().coerceIn(0, maxIndex)
        val endTy = floor(maxWorldY / tileSizePx).toInt().coerceIn(0, maxIndex)

        val result = ArrayList<Triple<MapTileKey, Float, Float>>()
        val totalTiles = 1 shl zoom
        for (ty in startTy..endTy) {
            for (tx in startTx..endTx) {
                val wrappedX = ((tx % totalTiles) + totalTiles) % totalTiles
                val left = (widthPx / 2.0 + (tx * tileSizePx - centerWorldX)).toFloat()
                val top = (heightPx / 2.0 + (ty * tileSizePx - centerWorldY)).toFloat()
                result.add(Triple(MapTileKey(zoom, wrappedX, ty), left, top))
            }
        }
        return result
    }
}

/**
 * Lightweight zero-dependency real street map tile cache using OpenStreetMap
 * and CartoDB Voyager (bright road map) with memory + disk caching and offline fallback.
 */
object MapTileCache {

    private const val TILE_SIZE = 256.0
    private const val MAX_ZOOM = 17
    private const val MIN_ZOOM = 5
    private const val MAX_MEMORY_TILES = 84
    private const val USER_AGENT = "YolKokpit/9.0 (Android Auto Route Logger)"

    private val memoryCache = LruCache<String, Bitmap>(MAX_MEMORY_TILES)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedRecently = ConcurrentHashMap<String, Long>()
    private const val RETRY_COOLDOWN_MS = 20_000L

    fun lngToNormX(lng: Double): Double = ((lng + 180.0) / 360.0).coerceIn(0.0, 1.0)

    fun latToNormY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.05112878, 85.05112878)
        val rad = clamped * (PI / 180.0)
        return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
    }

    fun computeFitViewport(
        points: List<RoutePoint>,
        widthPx: Float,
        heightPx: Float,
        paddingPx: Float,
        fallbackLat: Double? = null,
        fallbackLng: Double? = null
    ): MapViewport? {
        if (widthPx <= 16f || heightPx <= 16f) return null

        val minX: Double
        val maxX: Double
        val minY: Double
        val maxY: Double
        val singlePoint: Boolean

        if (points.size >= 2) {
            var loX = Double.MAX_VALUE
            var hiX = -Double.MAX_VALUE
            var loY = Double.MAX_VALUE
            var hiY = -Double.MAX_VALUE
            for (p in points) {
                val nx = lngToNormX(p.lng)
                val ny = latToNormY(p.lat)
                if (nx < loX) loX = nx
                if (nx > hiX) hiX = nx
                if (ny < loY) loY = ny
                if (ny > hiY) hiY = ny
            }
            minX = loX
            maxX = hiX
            minY = loY
            maxY = hiY
            singlePoint = (hiX - loX) < 1e-6 && (hiY - loY) < 1e-6
        } else {
            val lat = points.firstOrNull()?.lat ?: fallbackLat ?: return null
            val lng = points.firstOrNull()?.lng ?: fallbackLng ?: return null
            minX = lngToNormX(lng)
            maxX = minX
            minY = latToNormY(lat)
            maxY = minY
            singlePoint = true
        }

        val usableW = max(24.0, (widthPx - paddingPx * 2f).toDouble())
        val usableH = max(24.0, (heightPx - paddingPx * 2f).toDouble())

        val chosenZoom = if (singlePoint) {
            15
        } else {
            val dx = max(maxX - minX, 1e-7)
            val dy = max(maxY - minY, 1e-7)
            var z = MAX_ZOOM
            while (z > MIN_ZOOM) {
                val scale = (1 shl z) * TILE_SIZE
                if (dx * scale <= usableW && dy * scale <= usableH) {
                    break
                }
                z--
            }
            z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        }

        val scale = (1 shl chosenZoom) * TILE_SIZE
        val centerNormX = (minX + maxX) / 2.0
        val centerNormY = (minY + maxY) / 2.0
        return MapViewport(
            zoom = chosenZoom,
            centerWorldX = centerNormX * scale,
            centerWorldY = centerNormY * scale,
            tileSizePx = TILE_SIZE
        )
    }

    fun getCachedBitmap(context: Context, key: MapTileKey): Bitmap? {
        memoryCache.get(key.cacheKey)?.let { return it }
        val file = tileFile(context, key)
        if (file.exists() && file.length() > 100L) {
            val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (decoded != null) {
                memoryCache.put(key.cacheKey, decoded)
                return decoded
            }
        }
        return null
    }

    suspend fun fetchTile(context: Context, key: MapTileKey): Bitmap? = withContext(Dispatchers.IO) {
        getCachedBitmap(context, key)?.let { return@withContext it }

        val lastFail = failedRecently[key.cacheKey] ?: 0L
        if (System.currentTimeMillis() - lastFail < RETRY_COOLDOWN_MS) {
            return@withContext null
        }

        if (!inFlight.add(key.cacheKey)) return@withContext null
        try {
            val urls = listOf(
                "https://tile.openstreetmap.org/${key.z}/${key.x}/${key.y}.png",
                "https://a.basemaps.cartocdn.com/rastertiles/voyager/${key.z}/${key.x}/${key.y}.png",
                "https://b.basemaps.cartocdn.com/rastertiles/voyager/${key.z}/${key.x}/${key.y}.png"
            )
            for (urlStr in urls) {
                val bytes = downloadBytes(urlStr) ?: continue
                val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                if (bmp != null) {
                    memoryCache.put(key.cacheKey, bmp)
                    runCatching {
                        val file = tileFile(context, key)
                        file.parentFile?.mkdirs()
                        file.writeBytes(bytes)
                    }
                    failedRecently.remove(key.cacheKey)
                    return@withContext bmp
                }
            }
            failedRecently[key.cacheKey] = System.currentTimeMillis()
            null
        } finally {
            inFlight.remove(key.cacheKey)
        }
    }

    suspend fun preloadViewport(context: Context, viewport: MapViewport, widthPx: Float, heightPx: Float): Boolean {
        val tiles = viewport.visibleTiles(widthPx, heightPx)
        var anyLoaded = false
        for ((key, _, _) in tiles) {
            if (getCachedBitmap(context, key) != null) continue
            if (fetchTile(context, key) != null) {
                anyLoaded = true
            }
        }
        return anyLoaded
    }

    private fun downloadBytes(urlStr: String): ByteArray? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "image/png,image/*")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { it.readBytes() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun tileFile(context: Context, key: MapTileKey): File {
        val dir = File(context.cacheDir, "map_tiles_light_v2")
        return File(dir, "${key.cacheKey}.png")
    }
}
