package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.RoutePoint
import kotlin.math.max
import kotlin.math.min

@Composable
fun RoutePathCanvas(
    points: List<RoutePoint>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 4.dp,
    cornerRadius: Dp = 18.dp,
    showEmptyLabel: Boolean = true,
    isLiveRecording: Boolean = false
) {
    val borderColor = if (isLiveRecording) Color(0xFFFF4D5E).copy(alpha = 0.65f) else Color(0xFF243447)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xFF0A111A))
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gridStep = 48f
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

            if (points.size < 2) {
                drawCircle(
                    color = Color(0xFF2A425A),
                    radius = min(size.width, size.height) * 0.22f,
                    style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
                drawCircle(
                    color = if (isLiveRecording) Color(0xFFFF4D5E) else Color(0xFF00D4FF),
                    radius = 7f
                )
                return@Canvas
            }

            val pad = 22.dp.toPx().coerceAtMost(min(size.width, size.height) * 0.2f)
            val usableW = max(1f, size.width - pad * 2f)
            val usableH = max(1f, size.height - pad * 2f)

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
            val scale = min(usableW / lngSpan, usableH / latSpan)
            val offsetX = pad + (usableW - (lngSpan * scale).toFloat()) / 2f
            val offsetY = pad + (usableH - (latSpan * scale).toFloat()) / 2f

            fun toX(lng: Double) = offsetX + ((lng - minLng) * scale).toFloat()
            fun toY(lat: Double) = offsetY + ((maxLat - lat) * scale).toFloat()

            val fullPath = Path()
            points.forEachIndexed { idx, p ->
                val x = toX(p.lng)
                val y = toY(p.lat)
                if (idx == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
            }
            val sw = strokeWidth.toPx()
            drawPath(
                path = fullPath,
                color = Color(0x3300D4FF),
                style = Stroke(width = sw * 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            val peak = max(points.maxOf { it.speedMps }, 12f)
            for (i in 0 until points.lastIndex) {
                val a = points[i]
                val b = points[i + 1]
                val speedFrac = (((a.speedMps + b.speedMps) / 2f) / peak).coerceIn(0f, 1f)
                val segColor = when {
                    speedFrac < 0.35f -> Color(0xFF2EE59D)
                    speedFrac < 0.70f -> Color(0xFF00D4FF)
                    speedFrac < 0.90f -> Color(0xFFFFB020)
                    else -> Color(0xFFFF4D5E)
                }
                drawLine(
                    color = segColor,
                    start = Offset(toX(a.lng), toY(a.lat)),
                    end = Offset(toX(b.lng), toY(b.lat)),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }

            val start = points.first()
            val end = points.last()
            drawCircle(Color(0xFF2EE59D), radius = sw * 1.35f, center = Offset(toX(start.lng), toY(start.lat)))
            drawCircle(Color.White, radius = sw * 0.55f, center = Offset(toX(start.lng), toY(start.lat)))
            drawCircle(Color(0xFFFF4D5E), radius = sw * 1.4f, center = Offset(toX(end.lng), toY(end.lat)))
            drawCircle(Color.White, radius = sw * 0.55f, center = Offset(toX(end.lng), toY(end.lat)))
        }

        if (points.size < 2 && showEmptyLabel) {
            Text(
                text = if (isLiveRecording) "Hareket ettikçe yol izi çizilecek" else "Rota izi yok",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
