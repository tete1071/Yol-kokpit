package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MapTileCache
import com.example.data.RoutePoint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a real dark-themed street map (OpenStreetMap data via CartoDB Dark Matter)
 * with the recorded GPS route overlaid as a speed-colored neon track.
 * Gracefully falls back to a sleek carbon tactical grid when offline.
 */
@Composable
fun RoutePathCanvas(
    points: List<RoutePoint>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 4.dp,
    cornerRadius: Dp = 18.dp,
    showEmptyLabel: Boolean = true,
    showAttribution: Boolean = false,
    isLiveRecording: Boolean = false,
    fallbackLat: Double? = null,
    fallbackLng: Double? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val borderColor = if (isLiveRecording) Color(0xFFFF4D5E).copy(alpha = 0.72f) else Color(0xFF28394D)
    var tileRevision by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xFF0A1018))
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val padPx = with(density) {
            (if (showEmptyLabel) 26.dp else 10.dp).toPx()
        }.coerceAtMost(min(widthPx, heightPx) * 0.24f)

        val viewport = remember(points.size, points.firstOrNull(), points.lastOrNull(), widthPx, heightPx, fallbackLat, fallbackLng) {
            MapTileCache.computeFitViewport(
                points = points,
                widthPx = widthPx,
                heightPx = heightPx,
                paddingPx = padPx,
                fallbackLat = fallbackLat,
                fallbackLng = fallbackLng
            )
        }

        // Preload visible real street map tiles asynchronously whenever the route bounds change
        LaunchedEffect(viewport) {
            if (viewport != null) {
                val loadedAny = MapTileCache.preloadViewport(context, viewport, widthPx, heightPx)
                if (loadedAny) {
                    tileRevision++
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read tileRevision inside draw scope so newly downloaded tiles trigger instant redraw
            val rev = tileRevision
            var drewAnyTile = false

            if (viewport != null && rev >= 0) {
                val visible = viewport.visibleTiles(size.width, size.height)
                val tilePx = viewport.tileSizePx.roundToInt()
                for ((key, left, top) in visible) {
                    val bmp = MapTileCache.getCachedBitmap(context, key)
                    if (bmp != null) {
                        drawImage(
                            image = bmp.asImageBitmap(),
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(tilePx + 1, tilePx + 1)
                        )
                        drewAnyTile = true
                    }
                }
            }

            // Sleek tactical fallback grid when tiles are loading or offline
            if (!drewAnyTile) {
                val gridStep = 44f
                val gridColor = Color(0xFF172536)
                var gx = gridStep
                while (gx < size.width) {
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    gx += gridStep
                }
                var gy = gridStep
                while (gy < size.height) {
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                    gy += gridStep
                }
            } else {
                // Slight dim tint so the neon speed-colored route pops clearly over street labels
                drawRect(color = Color(0x28060B12))
            }

            if (points.size < 2) {
                val center = if (viewport != null) {
                    val lat = points.firstOrNull()?.lat ?: fallbackLat
                    val lng = points.firstOrNull()?.lng ?: fallbackLng
                    if (lat != null && lng != null) {
                        val (cx, cy) = viewport.projectToScreen(lat, lng, size.width, size.height)
                        Offset(cx, cy)
                    } else {
                        Offset(size.width / 2f, size.height / 2f)
                    }
                } else {
                    Offset(size.width / 2f, size.height / 2f)
                }

                val accent = if (isLiveRecording) Color(0xFFFF4D5E) else Color(0xFF00D4FF)
                drawCircle(
                    color = accent.copy(alpha = 0.25f),
                    radius = min(size.width, size.height) * 0.20f,
                    center = center
                )
                drawCircle(
                    color = accent.copy(alpha = 0.7f),
                    radius = min(size.width, size.height) * 0.20f,
                    center = center,
                    style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
                drawCircle(color = accent, radius = 8f, center = center)
                drawCircle(color = Color.White, radius = 3.5f, center = center)
                return@Canvas
            }

            // Project route points onto the exact Mercator viewport so roads align pixel-for-pixel
            val projected: List<Offset> = if (viewport != null) {
                points.map { p ->
                    val (px, py) = viewport.projectToScreen(p.lat, p.lng, size.width, size.height)
                    Offset(px, py)
                }
            } else {
                var minLat = Double.MAX_VALUE
                var maxLat = -Double.MAX_VALUE
                var minLng = Double.MAX_VALUE
                var maxLng = -Double.MAX_VALUE
                for (p in points) {
                    if (p.lat < minLat) minLat = p.lat
                    if (p.lat > maxLat) maxLat = p.lat
                    if (p.lng < minLng) minLng = p.lng
                    if (p.lng > maxLng) maxLng = p.lng
                }
                val latSpan = max(maxLat - minLat, 0.0004)
                val lngSpan = max(maxLng - minLng, 0.0004)
                val usableW = max(1f, size.width - padPx * 2f)
                val usableH = max(1f, size.height - padPx * 2f)
                val scale = min(usableW / lngSpan, usableH / latSpan)
                val ox = padPx + (usableW - (lngSpan * scale).toFloat()) / 2f
                val oy = padPx + (usableH - (latSpan * scale).toFloat()) / 2f
                points.map { p ->
                    Offset(
                        ox + ((p.lng - minLng) * scale).toFloat(),
                        oy + ((maxLat - p.lat) * scale).toFloat()
                    )
                }
            }

            val fullPath = Path()
            projected.forEachIndexed { idx, pt ->
                if (idx == 0) fullPath.moveTo(pt.x, pt.y) else fullPath.lineTo(pt.x, pt.y)
            }
            val sw = strokeWidth.toPx()

            // Dark casing + outer neon glow for crisp readability over real roads
            drawPath(
                path = fullPath,
                color = Color(0xAA05080E),
                style = Stroke(width = sw * 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = fullPath,
                color = Color(0x4000D4FF),
                style = Stroke(width = sw * 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Speed-colored route segments
            val peak = max(points.maxOf { it.speedMps }, 12f)
            for (i in 0 until points.lastIndex) {
                val speedFrac = (((points[i].speedMps + points[i + 1].speedMps) / 2f) / peak).coerceIn(0f, 1f)
                val segColor = when {
                    speedFrac < 0.35f -> Color(0xFF2EE59D)
                    speedFrac < 0.70f -> Color(0xFF00D4FF)
                    speedFrac < 0.90f -> Color(0xFFFFD026)
                    else -> Color(0xFFFF4D5E)
                }
                drawLine(
                    color = segColor,
                    start = projected[i],
                    end = projected[i + 1],
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }

            val startPt = projected.first()
            val endPt = projected.last()
            drawCircle(Color(0x552EE59D), radius = sw * 2.1f, center = startPt)
            drawCircle(Color(0xFF2EE59D), radius = sw * 1.35f, center = startPt)
            drawCircle(Color.White, radius = sw * 0.55f, center = startPt)

            drawCircle(Color(0x55FF4D5E), radius = sw * 2.2f, center = endPt)
            drawCircle(Color(0xFFFF4D5E), radius = sw * 1.4f, center = endPt)
            drawCircle(Color.White, radius = sw * 0.55f, center = endPt)
        }

        if (points.size < 2 && showEmptyLabel) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .background(Color(0xCC0A111B), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isLiveRecording) "Hareket ettikçe yol izi haritada çizilecek" else "Henüz GPS rota izi yok",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1)
                )
            }
        }

        if (showAttribution) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color(0x99060A10), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "© OpenStreetMap",
                    fontSize = 9.sp,
                    color = Color(0xFFCBD5E1)
                )
            }
        }
    }
}
