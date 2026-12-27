package com.example.car

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.example.data.DriveTelemetry
import com.example.data.GaugeStyle
import com.example.data.MapTileCache
import com.example.data.NavigationHelper
import com.example.data.RoutePoint
import com.example.data.SpeedUnit
import com.example.data.TripState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Split-view layout renderers for the Android Auto widescreen cluster surface:
 * - SPLIT_MAP: live compact dial + real dark street map canvas with route polyline
 * - ECO_SCORE: radial 0–100 driving score meter + smoothness breakdown + compact dial
 * - TRIP_COMPUTER: 6 rich telemetry cards (km, min, avg, max, altitude/climb, 0–100/slope) + central speed ring
 */
object ClusterLayouts {

    fun drawSplitMapLayout(
        context: Context,
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        area: RectF,
        telemetry: DriveTelemetry,
        animatedSpeed: Float,
        maxScale: Float,
        speedLimit: Int,
        unit: SpeedUnit,
        accent: Int,
        isOverLimit: Boolean,
        mapZoomOffset: Int,
        style: GaugeStyle
    ) {
        val gap = area.width() * 0.025f
        val leftW = area.width() * 0.38f
        val leftRect = RectF(area.left, area.top, area.left + leftW, area.bottom)
        val mapRect = RectF(leftRect.right + gap, area.top, area.right, area.bottom)

        // Left side: Compact live dial + km/dk mini footer
        val dialR = min(leftRect.width() * 0.44f, leftRect.height() * 0.37f)
        val dialCx = leftRect.centerX()
        val dialCy = leftRect.top + dialR + leftRect.height() * 0.05f
        drawCompactSpeedRing(canvas, dispFont, monFont, dialCx, dialCy, dialR, animatedSpeed, maxScale, speedLimit, unit, accent, isOverLimit)

        val statTop = dialCy + dialR + leftRect.height() * 0.06f
        val statH = max(40f, leftRect.bottom - statTop)
        val halfW = (leftRect.width() - gap * 0.7f) / 2f
        val distVal = String.format(Locale("tr", "TR"), "%.1f", telemetry.distanceMeters * unit.distanceFactorFromMeters)
        val durStr = NavigationHelper.formatDurationMinutesTr(telemetry.elapsedSeconds)
        drawMiniStatCard(canvas, dispFont, monFont, RectF(leftRect.left, statTop, leftRect.left + halfW, statTop + statH), "MESAFE", "$distVal ${unit.distanceLabel}", accent)
        drawMiniStatCard(canvas, dispFont, monFont, RectF(leftRect.right - halfW, statTop, leftRect.right, statTop + statH), "SÜRE", durStr, Color.parseColor("#2EE59D"))

        // Right side: Live real dark street map canvas
        val corner = 24f
        val save = canvas.save()
        val clipPath = Path().apply { addRoundRect(mapRect, corner, corner, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        canvas.drawColor(Color.parseColor("#080D14"))

        val pts = telemetry.activeRoutePoints
        val fallbackLat = telemetry.latitude
        val fallbackLng = telemetry.longitude
        val mapPoints = when {
            pts.isNotEmpty() -> pts
            fallbackLat != null && fallbackLng != null -> listOf(RoutePoint(fallbackLat, fallbackLng, telemetry.currentSpeedMps))
            else -> emptyList()
        }

        val viewport = if (mapPoints.isNotEmpty()) {
            val base = MapTileCache.computeFitViewport(
                points = mapPoints,
                widthPx = mapRect.width(),
                heightPx = mapRect.height(),
                paddingPx = 42f
            )
            base?.let { vp ->
                val adjustedZoom = (vp.zoom + mapZoomOffset).coerceIn(10, 17)
                if (adjustedZoom == vp.zoom) {
                    vp
                } else {
                    val scaleRatio = if (adjustedZoom >= vp.zoom) {
                        (1 shl (adjustedZoom - vp.zoom)).toDouble()
                    } else {
                        1.0 / (1 shl (vp.zoom - adjustedZoom)).toDouble()
                    }
                    vp.copy(
                        zoom = adjustedZoom,
                        centerWorldX = vp.centerWorldX * scaleRatio,
                        centerWorldY = vp.centerWorldY * scaleRatio
                    )
                }
            }
        } else null

        var drewTiles = false
        canvas.drawRect(mapRect, Paint().apply { color = Color.parseColor("#E8ECEF") })
        if (viewport != null) {
            val tiles = viewport.visibleTiles(mapRect.width(), mapRect.height())
            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
            val tilePx = viewport.tileSizePx.toFloat()
            tiles.forEach { (key, screenLeft, screenTop) ->
                val bmp = MapTileCache.getCachedBitmap(context, key)
                if (bmp != null) {
                    val dst = RectF(
                        mapRect.left + screenLeft,
                        mapRect.top + screenTop,
                        mapRect.left + screenLeft + tilePx + 1f,
                        mapRect.top + screenTop + tilePx + 1f
                    )
                    canvas.drawBitmap(bmp, null, dst, tilePaint)
                    drewTiles = true
                }
            }
        }

        if (!drewTiles) {
            val gridPaint = Paint().apply { color = Color.parseColor("#D3DCE6"); strokeWidth = 1.5f }
            val step = 36f
            var gx = mapRect.left
            while (gx < mapRect.right) {
                canvas.drawLine(gx, mapRect.top, gx, mapRect.bottom, gridPaint)
                gx += step
            }
            var gy = mapRect.top
            while (gy < mapRect.bottom) {
                canvas.drawLine(mapRect.left, gy, mapRect.right, gy, gridPaint)
                gy += step
            }
        }

        // Draw live route track polyline over the bright real street map
        if (viewport != null && pts.size >= 2) {
            val path = Path()
            pts.forEachIndexed { idx, p ->
                val (sx, sy) = viewport.projectToScreen(p.lat, p.lng, mapRect.width(), mapRect.height())
                if (idx == 0) path.moveTo(mapRect.left + sx, mapRect.top + sy)
                else path.lineTo(mapRect.left + sx, mapRect.top + sy)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = 13f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                color = Color.argb(90, 15, 23, 42)
            })
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = 10f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                color = Color.argb(240, 255, 255, 255)
            })
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = 5.5f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#0284C7")
            })
            val (startX, startY) = viewport.projectToScreen(pts.first().lat, pts.first().lng, mapRect.width(), mapRect.height())
            canvas.drawCircle(mapRect.left + startX, mapRect.top + startY, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            canvas.drawCircle(mapRect.left + startX, mapRect.top + startY, 6.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#059669") })
            val (endX, endY) = viewport.projectToScreen(pts.last().lat, pts.last().lng, mapRect.width(), mapRect.height())
            canvas.drawCircle(mapRect.left + endX, mapRect.top + endY, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 220, 38, 38) })
            canvas.drawCircle(mapRect.left + endX, mapRect.top + endY, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") })
            canvas.drawCircle(mapRect.left + endX, mapRect.top + endY, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        } else if (viewport != null && mapPoints.isNotEmpty()) {
            val p = mapPoints.last()
            val (cx, cy) = viewport.projectToScreen(p.lat, p.lng, mapRect.width(), mapRect.height())
            canvas.drawCircle(mapRect.left + cx, mapRect.top + cy, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(accent, 75) })
            canvas.drawCircle(mapRect.left + cx, mapRect.top + cy, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
            canvas.drawCircle(mapRect.left + cx, mapRect.top + cy, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        } else {
            canvas.drawText(
                "GPS konumu bekleniyor…",
                mapRect.centerX(), mapRect.centerY(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(dispFont, Typeface.BOLD)
                    textSize = 20f; textAlign = Paint.Align.CENTER; color = Color.parseColor("#8FA3BA")
                }
            )
        }

        // Top-left live pill on map
        val livePillText = if (telemetry.tripState == TripState.RUNNING) "● CANLI ROTA · ${pts.size} nokta" else "HARİTA · ${style.displayName}"
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD); textSize = 15f; color = Color.WHITE
        }
        val pillW = pillPaint.measureText(livePillText) + 28f
        val pillRect = RectF(mapRect.left + 14f, mapRect.top + 14f, mapRect.left + 14f + pillW, mapRect.top + 48f)
        canvas.drawRoundRect(pillRect, 17f, 17f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 10, 14, 22) })
        canvas.drawText(livePillText, pillRect.left + 14f, pillRect.centerY() + 5f, pillPaint)

        // Bottom-right © OpenStreetMap attribution
        if (drewTiles) {
            canvas.drawText(
                "© OpenStreetMap",
                mapRect.right - 14f, mapRect.bottom - 12f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = monFont; textSize = 11f; textAlign = Paint.Align.RIGHT
                    color = Color.argb(185, 220, 232, 245)
                }
            )
        }

        canvas.restoreToCount(save)
        canvas.drawRoundRect(
            mapRect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = 2.5f
                color = ColorUtils.setAlphaComponent(accent, 140)
            }
        )
    }

    fun drawEcoScoreLayout(
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        area: RectF,
        telemetry: DriveTelemetry,
        animatedSpeed: Float,
        maxScale: Float,
        speedLimit: Int,
        unit: SpeedUnit,
        accent: Int,
        isOverLimit: Boolean
    ) {
        val gap = area.width() * 0.028f
        val colW = (area.width() - gap * 2f) / 3f

        // Left: Radial Eco / Driving Score Meter (0..100)
        val scoreRect = RectF(area.left, area.top, area.left + colW, area.bottom)
        drawPanelBackground(canvas, scoreRect, Color.parseColor("#2EE59D"))
        val score = telemetry.drivingScore.coerceIn(0, 100)
        val scoreColor = when {
            score >= 85 -> Color.parseColor("#2EE59D")
            score >= 65 -> Color.parseColor("#FFB020")
            else -> Color.parseColor("#FF4D5E")
        }
        val sR = min(scoreRect.width(), scoreRect.height()) * 0.34f
        val sCx = scoreRect.centerX()
        val sCy = scoreRect.centerY() - scoreRect.height() * 0.06f
        val sArc = RectF(sCx - sR, sCy - sR, sCx + sR, sCy + sR)
        canvas.drawArc(sArc, 135f, 270f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 16f; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#182532")
        })
        canvas.drawArc(sArc, 135f, 270f * (score / 100f), false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 16f; strokeCap = Paint.Cap.ROUND; color = scoreColor
        })
        canvas.drawText(
            score.toString(),
            sCx, sCy + sR * 0.24f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD); textSize = (sR * 0.85f).coerceIn(28f, 68f)
                textAlign = Paint.Align.CENTER; color = Color.WHITE
            }
        )
        canvas.drawText(
            "SÜRÜŞ SKORU",
            sCx, sCy + sR * 0.54f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD); textSize = 13f
                letterSpacing = 0.1f; textAlign = Paint.Align.CENTER; color = scoreColor
            }
        )
        val ecoTip = when {
            score >= 90 -> "İpek gibi sürüş!"
            score >= 75 -> "Gayet dengeli"
            else -> "Yumuşak gaz/fren önerilir"
        }
        canvas.drawText(
            ecoTip, sCx, scoreRect.bottom - scoreRect.height() * 0.10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.NORMAL); textSize = 16f
                textAlign = Paint.Align.CENTER; color = Color.parseColor("#CBD5E1")
            }
        )

        // Center: Compact Speed Dial
        val midCx = area.left + colW + gap + colW / 2f
        val midCy = area.centerY()
        val dialR = min(colW * 0.46f, area.height() * 0.46f)
        drawCompactSpeedRing(canvas, dispFont, monFont, midCx, midCy, dialR, animatedSpeed, maxScale, speedLimit, unit, accent, isOverLimit)

        // Right: Smoothness Event Bars
        val rightRect = RectF(area.right - colW, area.top, area.right, area.bottom)
        drawPanelBackground(canvas, rightRect, accent)
        val pad = rightRect.width() * 0.10f
        canvas.drawText(
            "EKO ANALİZ",
            rightRect.left + pad, rightRect.top + rightRect.height() * 0.18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD); textSize = 16f
                letterSpacing = 0.1f; color = accent
            }
        )
        val barRows = listOf(
            Triple("Sert Fren", telemetry.hardBrakeCount, Color.parseColor("#FF4D5E")),
            Triple("Ani Gaz", telemetry.hardAccelCount, Color.parseColor("#FFB020")),
            Triple("Dur-Kalk", telemetry.recentStopGoCount, Color.parseColor("#00D4FF")),
            Triple("Tırmanış", telemetry.elevationGainMeters.toInt(), Color.parseColor("#2EE59D"))
        )
        val rowStart = rightRect.top + rightRect.height() * 0.30f
        val rowStep = (rightRect.height() * 0.62f) / barRows.size
        barRows.forEachIndexed { idx, (label, value, barColor) ->
            val y = rowStart + idx * rowStep
            val unitSuffix = if (label == "Tırmanış") " m" else ""
            canvas.drawText(label, rightRect.left + pad, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD); textSize = 16f; this.color = Color.parseColor("#CBD5E1")
            })
            canvas.drawText("$value$unitSuffix", rightRect.right - pad, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD); textSize = 18f; textAlign = Paint.Align.RIGHT; this.color = barColor
            })
            val barRect = RectF(rightRect.left + pad, y + 10f, rightRect.right - pad, y + 18f)
            canvas.drawRoundRect(barRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.parseColor("#182532") })
            val norm = when (label) {
                "Tırmanış" -> (value / 300f).coerceIn(0f, 1f)
                else -> (value / 8f).coerceIn(0f, 1f)
            }
            if (norm > 0.02f) {
                canvas.drawRoundRect(
                    RectF(barRect.left, barRect.top, barRect.left + barRect.width() * norm, barRect.bottom),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = barColor }
                )
            }
        }
    }

    fun drawTripComputerLayout(
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        area: RectF,
        telemetry: DriveTelemetry,
        animatedSpeed: Float,
        maxScale: Float,
        speedLimit: Int,
        unit: SpeedUnit,
        accent: Int,
        isOverLimit: Boolean
    ) {
        val gap = area.width() * 0.022f
        val sideW = area.width() * 0.31f
        val rowGap = area.height() * 0.06f
        val cardH = (area.height() - rowGap * 2f) / 3f

        val distVal = String.format(Locale("tr", "TR"), "%.1f", telemetry.distanceMeters * unit.distanceFactorFromMeters)
        val durStr = NavigationHelper.formatDurationMinutesTr(telemetry.elapsedSeconds)
        val avgStr = if (telemetry.elapsedSeconds > 0L && telemetry.distanceMeters >= 5.0) {
            String.format(Locale("tr", "TR"), "%.0f %s", telemetry.averageSpeedMps * unit.factorFromMps, unit.label)
        } else "—"
        val maxStr = if (telemetry.maxSpeedMps >= 0.5f) {
            "${NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit)} ${unit.label}"
        } else "—"
        val altStr = telemetry.altitudeMeters?.let { "${it.toInt()} m" } ?: "—"
        val slopeStr = String.format(Locale.US, "%+.1f%%", telemetry.slopePercent)

        // Left 3 stacked cards
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.left, area.top, area.left + sideW, area.top + cardH), "MESAFE", "$distVal ${unit.distanceLabel}", accent)
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.left, area.top + cardH + rowGap, area.left + sideW, area.top + cardH * 2 + rowGap), "SÜRE", durStr, Color.parseColor("#2EE59D"))
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.left, area.bottom - cardH, area.left + sideW, area.bottom), "ORTALAMA", avgStr, Color.parseColor("#38BDF8"))

        // Right 3 stacked cards
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.right - sideW, area.top, area.right, area.top + cardH), "EN YÜKSEK", maxStr, Color.parseColor("#FF4D5E"))
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.right - sideW, area.top + cardH + rowGap, area.right, area.top + cardH * 2 + rowGap), "RAKIM / TIRMANIŞ", "$altStr · +${telemetry.elevationGainMeters.toInt()}m", Color.parseColor("#FFB020"))
        drawMiniStatCard(canvas, dispFont, monFont, RectF(area.right - sideW, area.bottom - cardH, area.right, area.bottom), "EĞİM / 0–100", "$slopeStr · ${telemetry.formattedZeroToHundred()}", accent)

        // Center speed ring
        val midCx = area.centerX()
        val midCy = area.centerY()
        val dialR = min((area.width() - sideW * 2f - gap * 2f) * 0.48f, area.height() * 0.48f)
        drawCompactSpeedRing(canvas, dispFont, monFont, midCx, midCy, dialR, animatedSpeed, maxScale, speedLimit, unit, accent, isOverLimit)
    }

    private fun drawCompactSpeedRing(
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        cx: Float,
        cy: Float,
        r: Float,
        speed: Float,
        maxScale: Float,
        speedLimit: Int,
        unit: SpeedUnit,
        accent: Int,
        isOverLimit: Boolean
    ) {
        val active = if (isOverLimit) Color.parseColor("#FF3B4E") else accent
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r, intArrayOf(Color.parseColor("#131C27"), Color.parseColor("#080C12")), null, Shader.TileMode.CLAMP)
        })
        val arcRect = RectF(cx - r * 0.88f, cy - r * 0.88f, cx + r * 0.88f, cy + r * 0.88f)
        canvas.drawArc(arcRect, 135f, 270f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = (r * 0.09f).coerceIn(8f, 16f); strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#1A2534")
        })
        if (frac > 0.005f) {
            canvas.drawArc(arcRect, 135f, 270f * frac, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = (r * 0.09f).coerceIn(8f, 16f); strokeCap = Paint.Cap.ROUND; color = active
            })
        }
        val limRad = (135f + limFrac * 270f) * (PI / 180.0)
        canvas.drawCircle(
            cx + (r * 0.88f * cos(limRad)).toFloat(), cy + (r * 0.88f * sin(limRad)).toFloat(),
            (r * 0.048f).coerceIn(4f, 9f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
        )
        canvas.drawText(
            speed.toInt().toString(),
            cx, cy + r * 0.20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.68f).coerceIn(32f, 96f)
                textAlign = Paint.Align.CENTER
                color = if (isOverLimit) Color.parseColor("#FF5C6C") else Color.WHITE
            }
        )
        canvas.drawText(
            unit.label.uppercase(),
            cx, cy + r * 0.44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.14f).coerceIn(11f, 22f)
                letterSpacing = 0.14f; textAlign = Paint.Align.CENTER; color = active
            }
        )
    }

    private fun drawPanelBackground(canvas: Canvas, rect: RectF, accent: Int) {
        val corner = 22f
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    Color.parseColor("#131A24"), Color.parseColor("#0D1219"), Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(accent, 90)
            }
        )
    }

    private fun drawMiniStatCard(
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        rect: RectF,
        label: String,
        value: String,
        accent: Int
    ) {
        drawPanelBackground(canvas, rect, accent)
        val padL = rect.width() * 0.09f
        canvas.drawText(
            label,
            rect.left + padL, rect.top + rect.height() * 0.36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (rect.height() * 0.21f).coerceIn(10f, 18f)
                letterSpacing = 0.08f
                color = Color.parseColor("#94A3B8")
            }
        )
        canvas.drawText(
            value,
            rect.left + padL, rect.top + rect.height() * 0.78f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (rect.height() * 0.36f).coerceIn(15f, 32f)
                color = if (abs(value.length - 4) > 10) accent else Color.WHITE
            }
        )
    }
}
