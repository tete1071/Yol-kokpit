package com.example.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.data.ClusterLayoutMode
import com.example.data.ClusterTheme
import com.example.data.CoPilotMessage
import com.example.data.DriveProfile
import com.example.data.DriveTelemetry
import com.example.data.GaugeStyle
import com.example.data.GpsStatus
import com.example.data.NavigationHelper
import com.example.data.SpeedUnit
import com.example.data.TripState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object WidescreenClusterRenderer {

    private var cachedDisplayFont: Typeface? = null
    private var cachedMonoFont: Typeface? = null
    private var cachedCarbonShader: BitmapShader? = null

    private fun displayFont(context: Context): Typeface {
        cachedDisplayFont?.let { return it }
        return runCatching { ResourcesCompat.getFont(context, R.font.space_grotesk) }
            .getOrNull()
            ?.also { cachedDisplayFont = it }
            ?: Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun monoFont(context: Context): Typeface {
        cachedMonoFont?.let { return it }
        return runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }
            .getOrNull()
            ?.also { cachedMonoFont = it }
            ?: Typeface.MONOSPACE
    }

    private fun carbonShader(): BitmapShader {
        cachedCarbonShader?.let { return it }
        val tile = 16
        val bmp = Bitmap.createBitmap(tile, tile, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#0C1016"))
        val p1 = Paint().apply { color = Color.parseColor("#18202B") }
        val p2 = Paint().apply { color = Color.parseColor("#121821") }
        // Subtle twill carbon-fiber weave pattern
        c.drawRect(0f, 0f, 8f, 4f, p1)
        c.drawRect(8f, 4f, 16f, 8f, p1)
        c.drawRect(0f, 8f, 8f, 12f, p2)
        c.drawRect(8f, 12f, 16f, 16f, p2)
        c.drawRect(4f, 4f, 12f, 8f, Paint().apply { color = Color.parseColor("#1E2632") })
        c.drawRect(0f, 12f, 4f, 16f, Paint().apply { color = Color.parseColor("#1E2632") })
        c.drawRect(12f, 12f, 16f, 16f, Paint().apply { color = Color.parseColor("#1E2632") })
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            cachedCarbonShader = it
        }
    }

    fun renderPreviewBitmap(
        context: Context,
        telemetry: DriveTelemetry,
        style: GaugeStyle,
        unit: SpeedUnit,
        speedLimit: Int,
        latestAiMessage: CoPilotMessage? = null,
        clusterTheme: ClusterTheme = ClusterTheme.DYNAMIC,
        layoutMode: ClusterLayoutMode = ClusterLayoutMode.CLASSIC_CENTER,
        driveProfile: DriveProfile = DriveProfile.PERFORMANCE,
        bestZeroToHundredMs: Long = 0L,
        mapZoomOffset: Int = 0,
        width: Int = 960,
        height: Int = 520
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val speedVal = telemetry.currentSpeedMps * unit.factorFromMps.toFloat()
        drawCluster(
            context = context,
            canvas = canvas,
            fullWidth = width.toFloat(),
            fullHeight = height.toFloat(),
            safeArea = Rect(0, 0, width, height),
            telemetry = telemetry,
            animatedSpeed = speedVal,
            style = style,
            unit = unit,
            speedLimit = speedLimit,
            latestAiMessage = latestAiMessage,
            pulsePhase = 0.65f,
            clusterTheme = clusterTheme,
            layoutMode = layoutMode,
            driveProfile = driveProfile,
            bestZeroToHundredMs = bestZeroToHundredMs,
            mapZoomOffset = mapZoomOffset
        )
        return bitmap
    }

    private fun resolveThemeGlow(theme: ClusterTheme, style: GaugeStyle, speedFraction: Float): Int {
        return when (theme) {
            ClusterTheme.DYNAMIC -> when {
                speedFraction < 0.35f -> ColorUtils.blendARGB(Color.parseColor("#00D4FF"), Color.parseColor("#2EE59D"), speedFraction / 0.35f)
                speedFraction < 0.70f -> ColorUtils.blendARGB(Color.parseColor("#2EE59D"), Color.parseColor("#FFB800"), (speedFraction - 0.35f) / 0.35f)
                else -> ColorUtils.blendARGB(Color.parseColor("#FFB800"), Color.parseColor("#FF3B4E"), ((speedFraction - 0.70f) / 0.30f).coerceIn(0f, 1f))
            }
            ClusterTheme.GOLD -> Color.parseColor("#FFD026")
            ClusterTheme.CYAN -> Color.parseColor("#00D4FF")
            ClusterTheme.CRIMSON -> Color.parseColor("#FF3B4E")
            ClusterTheme.EMERALD -> Color.parseColor("#2EE59D")
            ClusterTheme.NIGHT_AMBER -> Color.parseColor("#FF9F1C")
        }.let { color ->
            if (theme == ClusterTheme.DYNAMIC && style == GaugeStyle.CLASSIC && speedFraction < 0.1f) {
                Color.parseColor("#FF9F1C")
            } else color
        }
    }

    fun drawCluster(
        context: Context,
        canvas: Canvas,
        fullWidth: Float,
        fullHeight: Float,
        safeArea: Rect?,
        telemetry: DriveTelemetry,
        animatedSpeed: Float,
        style: GaugeStyle,
        unit: SpeedUnit,
        speedLimit: Int,
        latestAiMessage: CoPilotMessage?,
        pulsePhase: Float,
        clusterTheme: ClusterTheme = ClusterTheme.DYNAMIC,
        layoutMode: ClusterLayoutMode = ClusterLayoutMode.CLASSIC_CENTER,
        driveProfile: DriveProfile = DriveProfile.PERFORMANCE,
        bestZeroToHundredMs: Long = 0L,
        mapZoomOffset: Int = 0
    ) {
        val dispFont = displayFont(context)
        val monFont = monoFont(context)

        val maxScale = if (unit == SpeedUnit.KMH) 260f else 160f
        val topBarScale = if (unit == SpeedUnit.KMH) 180f else 120f
        val speedClamped = animatedSpeed.coerceIn(0f, maxScale)
        val speedInt = speedClamped.toInt()
        val isOverLimit = speedInt > speedLimit
        val limitRatio = (speedClamped / speedLimit.coerceAtLeast(30).toFloat()).coerceIn(0f, 1.2f)
        val themeGlow = resolveThemeGlow(clusterTheme, style, limitRatio.coerceIn(0f, 1f))
        val activeAccent = if (isOverLimit) Color.parseColor("#FF3B4E") else themeGlow

        // 1. Full-screen deep obsidian background with subtle ambient glow
        canvas.drawColor(Color.parseColor("#06080C"))
        val bgGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                fullWidth * 0.5f,
                fullHeight * 0.50f,
                max(fullWidth, fullHeight) * 0.55f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(activeAccent, if (isOverLimit) 46 else 28),
                    Color.parseColor("#070A0F"),
                    Color.parseColor("#05070A")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, fullWidth, fullHeight, bgGlow)

        // Pulsing red safety border glow when exceeding speed limit
        if (isOverLimit) {
            val edgeAlpha = (60 + (110 * pulsePhase)).toInt().coerceIn(40, 175)
            canvas.drawRect(
                4f, 4f, fullWidth - 4f, fullHeight - 4f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 10f
                    color = ColorUtils.setAlphaComponent(Color.parseColor("#FF2B3D"), edgeAlpha)
                }
            )
        }

        // Compute safe unobstructed layout box
        val safeLeft = safeArea?.left?.toFloat()?.takeIf { it >= 0f } ?: 0f
        val safeTop = safeArea?.top?.toFloat()?.takeIf { it >= 0f } ?: 0f
        val safeRight = safeArea?.right?.toFloat()?.takeIf { it > safeLeft + 200f } ?: fullWidth
        val safeBottom = safeArea?.bottom?.toFloat()?.takeIf { it > safeTop + 160f } ?: fullHeight

        val padX = (safeRight - safeLeft) * 0.032f
        val padY = (safeBottom - safeTop) * 0.035f
        val left = safeLeft + padX
        val right = safeRight - padX
        val top = safeTop + padY
        val bottom = safeBottom - padY
        val usableW = max(240f, right - left)
        val usableH = max(180f, bottom - top)

        // 2. Top Status Row: Digital Clock + GPS / Recording Badge
        val headerH = usableH * 0.125f
        val headerBaseline = top + headerH * 0.72f
        val clockText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = (headerH * 0.72f).coerceIn(22f, 54f)
            color = Color.parseColor("#F5F8FC")
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(clockText, left, headerBaseline, clockPaint)
        val clockW = clockPaint.measureText(clockText)

        val (statusText, statusColor) = when {
            telemetry.tripState == TripState.RUNNING -> "KAYIT AKTİF" to Color.parseColor("#FF4D5E")
            telemetry.gpsStatus == GpsStatus.ACTIVE -> "GPS HAZIR" to Color.parseColor("#2EE59D")
            telemetry.gpsStatus == GpsStatus.SEARCHING -> "GPS ARANIYOR" to Color.parseColor("#FFB020")
            telemetry.gpsStatus == GpsStatus.DISABLED -> "GPS KAPALI" to Color.parseColor("#FF4D5E")
            else -> "GPS HAZIRLANIYOR" to Color.parseColor("#8FA3BA")
        }
        val dotX = left + clockW + headerH * 0.45f
        val dotY = headerBaseline - headerH * 0.23f
        val pulseAlpha = if (telemetry.tripState == TripState.RUNNING) {
            (150 + 105 * pulsePhase).toInt().coerceIn(0, 255)
        } else 255
        canvas.drawCircle(
            dotX, dotY,
            (headerH * 0.12f).coerceIn(4f, 8f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(statusColor, pulseAlpha)
            }
        )
        val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (headerH * 0.42f).coerceIn(13f, 28f)
            color = if (telemetry.tripState == TripState.RUNNING) Color.parseColor("#FF6E7A") else Color.parseColor("#C2CEDE")
            letterSpacing = 0.08f
        }
        canvas.drawText(statusText, dotX + headerH * 0.26f, headerBaseline - headerH * 0.08f, statusPaint)

        // Optional break reminder badge (after 90m continuous driving) or weather + profile pill on header center-right
        val weatherLabel = telemetry.weather?.shortLabel()
        val chipText = when {
            telemetry.breakReminderActive -> "☕ Mola Zamanı! (90+ dk)"
            weatherLabel != null -> "$weatherLabel  ·  ${driveProfile.displayName}"
            else -> "${driveProfile.displayName} · ${layoutMode.displayName}"
        }
        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (headerH * 0.34f).coerceIn(11f, 22f)
            color = if (telemetry.breakReminderActive) Color.parseColor("#FFD026") else Color.parseColor("#E2E8F0")
            textAlign = Paint.Align.RIGHT
        }
        val chipX = right - usableW * 0.02f
        val chipW = chipPaint.measureText(chipText) + 24f
        val chipRect = RectF(chipX - chipW, top + headerH * 0.14f, chipX + 8f, top + headerH * 0.84f)
        canvas.drawRoundRect(
            chipRect, headerH * 0.34f, headerH * 0.34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (telemetry.breakReminderActive) Color.argb(215, 66, 36, 10) else Color.argb(185, 16, 24, 34)
            }
        )
        canvas.drawRoundRect(
            chipRect, headerH * 0.34f, headerH * 0.34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = 1.5f
                color = if (telemetry.breakReminderActive) Color.parseColor("#FFB020") else ColorUtils.setAlphaComponent(activeAccent, 110)
            }
        )
        canvas.drawText(chipText, chipX - 6f, headerBaseline - headerH * 0.11f, chipPaint)

        // 3. Full-width Segmented Top Speed / RPM Strip
        val stripTop = top + headerH + usableH * 0.015f
        val stripH = (usableH * 0.055f).coerceIn(14f, 34f)
        val segCount = 46
        val gap = usableW * 0.0045f
        val segW = (usableW - gap * (segCount - 1)) / segCount
        val skew = stripH * 0.28f
        val topFrac = (speedClamped / topBarScale).coerceIn(0f, 1f)
        val segPath = Path()
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until segCount) {
            val sx = left + i * (segW + gap)
            val f = i.toFloat() / (segCount - 1)
            val isLit = f <= topFrac && speedClamped > 0.5f
            segPaint.color = when {
                !isLit -> Color.parseColor("#18202B")
                f >= 0.80f -> Color.parseColor("#FF3B4E")
                f >= 0.55f -> themeGlow
                else -> ColorUtils.blendARGB(Color.parseColor("#00D4FF"), themeGlow, f / 0.55f)
            }
            segPath.reset()
            segPath.moveTo(sx + skew, stripTop)
            segPath.lineTo(sx + segW + skew, stripTop)
            segPath.lineTo(sx + segW, stripTop + stripH)
            segPath.lineTo(sx, stripTop + stripH)
            segPath.close()
            canvas.drawPath(segPath, segPaint)
        }

        // Top scale labels (0, 60, 120, 180 or mph equivalents)
        val scaleTopY = stripTop + stripH + (usableH * 0.036f).coerceIn(14f, 26f)
        val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = (usableH * 0.033f).coerceIn(11f, 21f)
            color = Color.parseColor("#7D8FA6")
        }
        val labels = if (unit == SpeedUnit.KMH) listOf("0", "60", "120", "180") else listOf("0", "40", "80", "120")
        labels.forEachIndexed { idx, txt ->
            val frac = idx / 3f
            scalePaint.textAlign = when (idx) {
                0 -> Paint.Align.LEFT
                3 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(txt, left + frac * usableW, scaleTopY, scalePaint)
        }

        // 4. Bottom AI / Trip Waveform Bar
        val bottomBarH = (usableH * 0.145f).coerceIn(48f, 92f)
        val bottomBarTop = bottom - bottomBarH
        val bottomRect = RectF(left, bottomBarTop, right, bottom)
        canvas.drawRoundRect(
            bottomRect,
            bottomBarH * 0.34f,
            bottomBarH * 0.34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D90F151E") }
        )
        canvas.drawRoundRect(
            bottomRect,
            bottomBarH * 0.34f,
            bottomBarH * 0.34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 2f
                color = if (telemetry.tripState == TripState.RUNNING) {
                    ColorUtils.setAlphaComponent(Color.parseColor("#FF4D5E"), 120)
                } else Color.parseColor("#223043")
            }
        )

        // Left indicator circle inside bottom bar
        val indR = bottomBarH * 0.28f
        val indCx = bottomRect.left + bottomBarH * 0.52f
        val indCy = bottomRect.centerY()
        val barDotColor = when {
            telemetry.tripState == TripState.RUNNING -> Color.parseColor("#FF4D5E")
            latestAiMessage != null -> Color.parseColor("#00D4FF")
            else -> themeGlow
        }
        canvas.drawCircle(indCx, indCy, indR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(barDotColor, 48) })
        canvas.drawCircle(indCx, indCy, indR * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barDotColor })

        val barTitle = when {
            latestAiMessage != null -> latestAiMessage.text
            telemetry.tripState == TripState.RUNNING -> "Yol Kaydı Aktif · ${telemetry.activeRoutePoints.size} GPS noktası"
            telemetry.tripState == TripState.PAUSED -> "Yol Kaydı Duraklatıldı · Devam için dokun"
            else -> "YolKokpit Asistan · Sürüşe Hazır"
        }
        val barSub = buildString {
            append(style.displayName)
            append(" Kadran · Yön ")
            append(telemetry.formattedHeadingCardinal())
            append(" ")
            append(telemetry.formattedHeadingDegrees())
            append(" · Eğim ")
            append(String.format(Locale.US, "%%%+.1f", telemetry.slopePercent))
        }

        val textLeft = indCx + indR + bottomBarH * 0.28f
        val eqStartX = bottomRect.left + bottomRect.width() * 0.46f
        val maxTextW = max(120f, eqStartX - textLeft - 24f)
        val barTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (bottomBarH * 0.30f).coerceIn(13f, 26f)
            color = Color.parseColor("#F0F5FC")
        }
        val trimmedTitle = ellipsizeText(barTitle, barTitlePaint, maxTextW)
        canvas.drawText(trimmedTitle, textLeft, indCy - bottomBarH * 0.04f, barTitlePaint)

        val barSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.NORMAL)
            textSize = (bottomBarH * 0.22f).coerceIn(10f, 18f)
            color = Color.parseColor("#8FA3BA")
        }
        canvas.drawText(ellipsizeText(barSub, barSubPaint, maxTextW), textLeft, indCy + bottomBarH * 0.28f, barSubPaint)

        // Glowing animated equalizer dot line on the right half of bottom bar
        val eqEndX = bottomRect.right - bottomBarH * 0.45f
        val eqCount = 40
        val eqStep = (eqEndX - eqStartX) / (eqCount - 1)
        val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until eqCount) {
            val ex = eqStartX + i * eqStep
            val wave = if (telemetry.tripState == TripState.RUNNING || speedClamped > 2f) {
                (0.55f + 0.45f * sin(pulsePhase * 2f * PI + i * 0.45)).toFloat()
            } else {
                0.35f + 0.25f * sin(i * 0.6).toFloat()
            }
            val dotRadius = (bottomBarH * 0.065f).coerceIn(2.2f, 5.2f) * (0.65f + wave * 0.65f)
            val alpha = (110 + (145 * wave)).toInt().coerceIn(70, 255)
            eqPaint.color = ColorUtils.setAlphaComponent(barDotColor, alpha)
            canvas.drawCircle(ex, indCy, dotRadius, eqPaint)
        }

        // 5. Middle Telemetry Zone — switches cleanly between 4 layouts!
        val midTop = scaleTopY + usableH * 0.025f
        val midBottom = bottomBarTop - usableH * 0.028f
        val midH = max(120f, midBottom - midTop)
        val midCy = (midTop + midBottom) / 2f
        val midArea = RectF(left, midTop, right, midBottom)

        when (layoutMode) {
            ClusterLayoutMode.SPLIT_MAP -> {
                ClusterLayouts.drawSplitMapLayout(
                    context = context,
                    canvas = canvas,
                    dispFont = dispFont,
                    monFont = monFont,
                    area = midArea,
                    telemetry = telemetry,
                    animatedSpeed = speedClamped,
                    maxScale = maxScale,
                    speedLimit = speedLimit,
                    unit = unit,
                    accent = activeAccent,
                    isOverLimit = isOverLimit,
                    mapZoomOffset = mapZoomOffset,
                    style = style
                )
            }
            ClusterLayoutMode.ECO_SCORE -> {
                ClusterLayouts.drawEcoScoreLayout(
                    canvas = canvas,
                    dispFont = dispFont,
                    monFont = monFont,
                    area = midArea,
                    telemetry = telemetry,
                    animatedSpeed = speedClamped,
                    maxScale = maxScale,
                    speedLimit = speedLimit,
                    unit = unit,
                    accent = activeAccent,
                    isOverLimit = isOverLimit
                )
            }
            ClusterLayoutMode.TRIP_COMPUTER -> {
                ClusterLayouts.drawTripComputerLayout(
                    canvas = canvas,
                    dispFont = dispFont,
                    monFont = monFont,
                    area = midArea,
                    telemetry = telemetry,
                    animatedSpeed = speedClamped,
                    maxScale = maxScale,
                    speedLimit = speedLimit,
                    unit = unit,
                    accent = activeAccent,
                    isOverLimit = isOverLimit
                )
            }
            ClusterLayoutMode.CLASSIC_CENTER -> {
                val dialRadius = min(midH * 0.56f, usableW * 0.215f)
                val dialCx = (left + right) / 2f
                val wingGap = usableW * 0.032f
                val sideCardW = max(100f, (dialCx - dialRadius - wingGap) - left)
                val cardGapY = midH * 0.065f
                val cardH = (midH - cardGapY) / 2f

                // Left cards: MESAFE & SÜRE
                val distVal = telemetry.distanceMeters * unit.distanceFactorFromMeters
                val distFormatted = String.format(Locale("tr", "TR"), "%.1f", distVal)
                drawGlassMetricCard(
                    canvas, dispFont, monFont,
                    RectF(left, midTop, left + sideCardW, midTop + cardH),
                    label = "MESAFE",
                    value = distFormatted,
                    unit = unit.distanceLabel,
                    unitColor = Color.parseColor("#FF4D5E")
                )

                val durMinutes = telemetry.elapsedSeconds / 60L
                val durSecs = telemetry.elapsedSeconds % 60L
                val (durValue, durUnit) = if (durMinutes >= 60L) {
                    String.format(Locale.US, "%d:%02d", durMinutes / 60L, durMinutes % 60L) to "sa"
                } else if (durMinutes > 0L) {
                    durMinutes.toString() to "dk"
                } else if (telemetry.elapsedSeconds > 0L) {
                    durSecs.toString() to "sn"
                } else {
                    "0" to "dk"
                }
                drawGlassMetricCard(
                    canvas, dispFont, monFont,
                    RectF(left, midTop + cardH + cardGapY, left + sideCardW, midBottom),
                    label = "SÜRE",
                    value = durValue,
                    unit = durUnit,
                    unitColor = Color.parseColor("#FF4D5E")
                )

                // Right cards: ORTALAMA & EN YÜKSEK
                val avgValStr = if (telemetry.elapsedSeconds > 0L && telemetry.distanceMeters >= 5.0) {
                    val avg = telemetry.averageSpeedMps * unit.factorFromMps
                    String.format(Locale("tr", "TR"), "%.0f", avg)
                } else "—"
                val avgUnit = if (avgValStr == "—") "" else unit.label
                drawGlassMetricCard(
                    canvas, dispFont, monFont,
                    RectF(right - sideCardW, midTop, right, midTop + cardH),
                    label = "ORTALAMA",
                    value = avgValStr,
                    unit = avgUnit,
                    unitColor = activeAccent
                )

                val maxValStr = if (telemetry.maxSpeedMps >= 0.5f) {
                    NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit).toString()
                } else "—"
                val maxUnit = if (maxValStr == "—") "" else unit.label
                val maxOver = telemetry.maxSpeedMps * unit.factorFromMps > speedLimit
                drawGlassMetricCard(
                    canvas, dispFont, monFont,
                    RectF(right - sideCardW, midTop + cardH + cardGapY, right, midBottom),
                    label = "EN YÜKSEK",
                    value = maxValStr,
                    unit = maxUnit,
                    unitColor = if (maxOver) Color.parseColor("#FF4D5E") else activeAccent,
                    valueColor = if (maxOver) Color.parseColor("#FF5C6C") else Color.parseColor("#F5F8FC")
                )

                // 6. Centerpiece Huge Dial (7 Switchable Styles!)
                when (style) {
                    GaugeStyle.SPORT -> drawSupercarCarbonDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, isOverLimit)
                    GaugeStyle.GT_DUAL -> ClusterDials.drawGtDualDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, isOverLimit, telemetry)
                    GaugeStyle.TRACK -> ClusterDials.drawTrackRallyDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, isOverLimit, telemetry, bestZeroToHundredMs)
                    GaugeStyle.HUD -> drawWidescreenHudDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, telemetry.accelerationMps2)
                    GaugeStyle.RETRO -> ClusterDials.drawRetroSynthDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, isOverLimit)
                    GaugeStyle.CLASSIC -> drawWidescreenClassicDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent, distVal)
                    GaugeStyle.MINIMAL -> drawWidescreenMinimalDial(canvas, dispFont, monFont, dialCx, midCy, dialRadius, speedClamped, maxScale, speedLimit, unit, activeAccent)
                }

                // Subtle page indicator dots right under the dial indicating active gauge style
                val dotsY = min(midBottom - 4f, midCy + dialRadius * 0.88f)
                val dotGap = (dialRadius * 0.088f).coerceIn(9f, 16f)
                val totalDotsW = dotGap * (GaugeStyle.entries.size - 1)
                GaugeStyle.entries.forEachIndexed { idx, gs ->
                    val dx = dialCx - totalDotsW / 2f + idx * dotGap
                    val selected = gs == style
                    canvas.drawCircle(
                        dx, dotsY,
                        if (selected) 5.2f else 3.5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (selected) activeAccent else Color.parseColor("#475569")
                        }
                    )
                }
            }
        }
    }

    private fun drawGlassMetricCard(
        canvas: Canvas,
        dispFont: Typeface,
        monFont: Typeface,
        rect: RectF,
        label: String,
        value: String,
        unit: String,
        unitColor: Int,
        valueColor: Int = Color.parseColor("#F5F8FC")
    ) {
        val corner = rect.height() * 0.20f
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    Color.parseColor("#131A24"),
                    Color.parseColor("#0D1219"),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.parseColor("#243041")
            }
        )

        val padL = rect.width() * 0.11f
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (rect.height() * 0.20f).coerceIn(12f, 24f)
            letterSpacing = 0.08f
            color = Color.parseColor("#94A3B8")
        }
        canvas.drawText(label, rect.left + padL, rect.top + rect.height() * 0.34f, labelPaint)

        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = (rect.height() * 0.44f).coerceIn(24f, 58f)
            color = valueColor
        }
        val valY = rect.top + rect.height() * 0.80f
        canvas.drawText(value, rect.left + padL, valY, valPaint)

        if (unit.isNotBlank()) {
            val valW = valPaint.measureText(value)
            val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (rect.height() * 0.22f).coerceIn(12f, 26f)
                color = unitColor
            }
            canvas.drawText(unit, rect.left + padL + valW + rect.width() * 0.04f, valY - 2f, unitPaint)
        }
    }

    private fun drawSupercarCarbonDial(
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
        activeAccent: Int,
        isOverLimit: Boolean
    ) {
        val startAngle = 138f
        val sweepTotal = 264f
        val redlineFrac = if (unit == SpeedUnit.KMH) 200f / maxScale else 120f / maxScale
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val gold = Color.parseColor("#FFD026")
        val red = Color.parseColor("#FF2B3D")

        // Subtle dark outer aura
        canvas.drawCircle(
            cx, cy, r * 1.12f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r * 1.12f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(if (isOverLimit) red else gold, 52),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Carbon-fiber circular dial background
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })

        // Outer metallic gold/red rim + inner dashed halo
        val outerArc = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(
            outerArc, startAngle - 8f, sweepTotal + 16f, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.032f).coerceIn(3f, 8f)
                color = Color.parseColor("#334155")
            }
        )
        canvas.drawArc(
            outerArc, startAngle, sweepTotal * redlineFrac, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.024f).coerceIn(2.5f, 6f)
                color = gold
            }
        )
        canvas.drawArc(
            outerArc, startAngle + sweepTotal * redlineFrac, sweepTotal * (1f - redlineFrac), false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.032f).coerceIn(3f, 8f)
                color = red
            }
        )

        // Subtle dashed inner ring
        canvas.drawCircle(
            cx, cy, r * 0.94f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(gold, 110)
                pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            }
        )

        // Heavy redline zone arc inside rim
        val redArcRect = RectF(cx - r * 0.89f, cy - r * 0.89f, cx + r * 0.89f, cy + r * 0.89f)
        canvas.drawArc(
            redArcRect,
            startAngle + sweepTotal * redlineFrac,
            sweepTotal * (1f - redlineFrac),
            false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.048f).coerceIn(5f, 12f)
                color = red
            }
        )

        // Ticks and crisp numeric labels
        val totalTicks = if (unit == SpeedUnit.KMH) 52 else 32
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (r * 0.135f).coerceIn(13f, 30f)
            textAlign = Paint.Align.CENTER
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        for (i in 0..totalTicks) {
            val f = i.toFloat() / totalTicks
            val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
            val isRed = f >= redlineFrac
            val isMajor = i % 4 == 0
            val outerR = r * 0.92f
            val innerR = r * if (isMajor) 0.79f else 0.855f
            tickPaint.strokeWidth = if (isMajor) (r * 0.025f).coerceIn(3f, 7f) else (r * 0.011f).coerceIn(1.5f, 3f)
            tickPaint.color = when {
                isRed -> red
                isMajor -> gold
                else -> ColorUtils.setAlphaComponent(gold, 155)
            }
            canvas.drawLine(
                cx + (innerR * cos(rad)).toFloat(),
                cy + (innerR * sin(rad)).toFloat(),
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                tickPaint
            )
            if (isMajor) {
                val labelVal = (f * maxScale).toInt()
                val labelR = r * 0.65f
                numPaint.color = if (isRed) Color.parseColor("#FF4D5E") else Color.parseColor("#F5F8FC")
                // Keep bottom spacing crisp around hub
                canvas.drawText(
                    labelVal.toString(),
                    cx + (labelR * cos(rad)).toFloat(),
                    cy + (labelR * sin(rad)).toFloat() + numPaint.textSize * 0.34f,
                    numPaint
                )
            }
        }

        // Inner golden graduated halo ring
        val innerRingR = r * 0.44f
        canvas.drawCircle(
            cx, cy, innerRingR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, innerRingR * 1.15f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(gold, 95),
                        ColorUtils.setAlphaComponent(gold, 28),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.45f, 0.78f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawArc(
            RectF(cx - innerRingR, cy - innerRingR, cx + innerRingR, cy + innerRingR),
            startAngle, sweepTotal, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = gold
            }
        )
        for (i in 0..36) {
            val f = i / 36f
            val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
            val isMajor = i % 6 == 0
            val r1 = innerRingR - if (isMajor) r * 0.042f else r * 0.022f
            canvas.drawLine(
                cx + (r1 * cos(rad)).toFloat(),
                cy + (r1 * sin(rad)).toFloat(),
                cx + (innerRingR * cos(rad)).toFloat(),
                cy + (innerRingR * sin(rad)).toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = if (isMajor) 2.5f else 1.3f
                    color = if (f >= redlineFrac) red else gold
                }
            )
        }

        // Razor-sharp glowing tapered golden needle
        val needleRad = (startAngle + frac * sweepTotal) * (PI / 180.0)
        val perpRad = needleRad + PI / 2.0
        val tipR = r * 0.88f
        val tailR = r * 0.14f
        val baseHalfW = r * 0.036f
        val needlePath = Path().apply {
            moveTo(cx + (tipR * cos(needleRad)).toFloat(), cy + (tipR * sin(needleRad)).toFloat())
            lineTo(cx + (baseHalfW * cos(perpRad)).toFloat(), cy + (baseHalfW * sin(perpRad)).toFloat())
            lineTo(cx - (tailR * cos(needleRad)).toFloat(), cy - (tailR * sin(needleRad)).toFloat())
            lineTo(cx - (baseHalfW * cos(perpRad)).toFloat(), cy - (baseHalfW * sin(perpRad)).toFloat())
            close()
        }
        canvas.drawPath(
            needlePath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isOverLimit) red else gold
            }
        )
        canvas.drawLine(
            cx, cy,
            cx + ((tipR * 0.96f) * cos(needleRad)).toFloat(),
            cy + ((tipR * 0.96f) * sin(needleRad)).toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                strokeWidth = (r * 0.012f).coerceIn(2f, 4f)
                strokeCap = Paint.Cap.ROUND
            }
        )

        // Speed limit notch triangle on outer ring
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        val limRad = (startAngle + limFrac * sweepTotal) * (PI / 180.0)
        canvas.drawCircle(
            cx + (r * 0.99f * cos(limRad)).toFloat(),
            cy + (r * 0.99f * sin(limRad)).toFloat(),
            (r * 0.032f).coerceIn(4f, 9f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
        )

        // Center brushed-metal medallion hub with YolKokpit branding
        val hubR = r * 0.255f
        canvas.drawCircle(cx, cy, hubR * 1.15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold })
        canvas.drawCircle(cx, cy, hubR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy - hubR * 0.3f, hubR * 1.3f,
                intArrayOf(Color.parseColor("#1D2A3A"), Color.parseColor("#080C12")),
                null,
                Shader.TileMode.CLAMP
            )
        })
        canvas.drawCircle(cx, cy, hubR * 0.90f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#00D4FF")
        })

        // Either bold live speed inside hub when moving (>1 km/h) or sleek YolKokpit mark
        if (speed >= 1.5f) {
            canvas.drawText(
                speed.toInt().toString(),
                cx,
                cy + hubR * 0.32f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(monFont, Typeface.BOLD)
                    textSize = (hubR * 0.88f).coerceIn(18f, 54f)
                    textAlign = Paint.Align.CENTER
                    color = if (isOverLimit) Color.parseColor("#FF5C6C") else Color.WHITE
                }
            )
        } else {
            canvas.drawText(
                "YK",
                cx,
                cy + hubR * 0.24f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(dispFont, Typeface.BOLD)
                    textSize = (hubR * 0.72f).coerceIn(16f, 44f)
                    textAlign = Paint.Align.CENTER
                    color = Color.parseColor("#00D4FF")
                }
            )
            canvas.drawText(
                "KOKPİT",
                cx,
                cy + hubR * 0.56f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(monFont, Typeface.BOLD)
                    textSize = (hubR * 0.24f).coerceIn(7f, 14f)
                    letterSpacing = 0.14f
                    textAlign = Paint.Align.CENTER
                    color = gold
                }
            )
        }

        // km/h (or mph) glowing unit below hub
        canvas.drawText(
            unit.label,
            cx,
            cy + r * 0.56f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.135f).coerceIn(13f, 28f)
                textAlign = Paint.Align.CENTER
                color = if (isOverLimit) red else gold
            }
        )
    }

    private fun drawWidescreenHudDial(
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
        accelMps2: Float
    ) {
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#061319") })
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(accent, 36)
            strokeWidth = 1.5f
        }
        canvas.drawLine(cx - r, cy, cx + r, cy, grid)
        canvas.drawLine(cx, cy - r, cx, cy + r, grid)
        grid.pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        canvas.drawCircle(cx, cy, r * 0.68f, grid)

        val startAngle = 140f
        val sweep = 260f
        val segments = 36
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = (r * 0.048f).coerceIn(5f, 12f) }
        for (i in 0 until segments) {
            val f = i.toFloat() / (segments - 1)
            val rad = (startAngle + f * sweep) * (PI / 180.0)
            val isLit = f <= frac && frac > 0.005f
            val rIn = r * if (i % 4 == 0) 0.77f else 0.82f
            val rOut = r * if (i % 4 == 0) 0.96f else 0.92f
            segPaint.color = when {
                !isLit -> Color.parseColor("#132730")
                f >= limFrac -> Color.parseColor("#FF3B4E")
                f >= limFrac * 0.85f -> Color.parseColor("#FFB020")
                else -> accent
            }
            canvas.drawLine(
                cx + (rIn * cos(rad)).toFloat(), cy + (rIn * sin(rad)).toFloat(),
                cx + (rOut * cos(rad)).toFloat(), cy + (rOut * sin(rad)).toFloat(),
                segPaint
            )
        }
        canvas.drawText(
            speed.toInt().toString(),
            cx, cy + r * 0.16f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.64f).coerceIn(42f, 128f)
                textAlign = Paint.Align.CENTER
                color = if (speed > speedLimit) Color.parseColor("#FF5C6C") else Color.parseColor("#F5F8FC")
            }
        )
        canvas.drawText(
            unit.label.uppercase(),
            cx, cy + r * 0.36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.12f).coerceIn(12f, 24f)
                letterSpacing = 0.16f
                textAlign = Paint.Align.CENTER
                color = accent
            }
        )
        // G-force horizontal bar
        val bw = r * 0.88f
        val bt = cy + r * 0.50f
        canvas.drawRoundRect(RectF(cx - bw / 2f, bt, cx + bw / 2f, bt + 10f), 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#132730") })
        val gNorm = (accelMps2 / 4.5f).coerceIn(-1f, 1f)
        val left = if (gNorm >= 0f) cx else cx + gNorm * (bw / 2f)
        val right = if (gNorm >= 0f) cx + gNorm * (bw / 2f) else cx
        canvas.drawRoundRect(RectF(left, bt, right, bt + 10f), 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (gNorm >= 0f) Color.parseColor("#2EE59D") else Color.parseColor("#FF4D5E")
        })
    }

    private fun drawWidescreenClassicDial(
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
        distVal: Double
    ) {
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r, intArrayOf(Color.parseColor("#2E1E0C"), Color.parseColor("#0D0904")), null, Shader.TileMode.CLAMP)
        })
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = (r * 0.045f).coerceIn(5f, 11f); color = Color.parseColor("#8A642E")
        })
        val start = 135f
        val sweep = 270f
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = (r * 0.135f).coerceIn(13f, 28f)
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#F5D393")
        }
        for (i in 0..26) {
            val f = i / 26f
            val rad = (start + f * sweep) * (PI / 180.0)
            val isMajor = i % 2 == 0
            val rIn = r * if (isMajor) 0.78f else 0.85f
            val rOut = r * 0.93f
            canvas.drawLine(
                cx + (rIn * cos(rad)).toFloat(), cy + (rIn * sin(rad)).toFloat(),
                cx + (rOut * cos(rad)).toFloat(), cy + (rOut * sin(rad)).toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = if (isMajor) 4.5f else 2f
                    strokeCap = Paint.Cap.ROUND
                    color = if (f >= limFrac) Color.parseColor("#FF4D5E") else Color.parseColor("#FFB020")
                }
            )
            if (i % 4 == 0) {
                canvas.drawText(
                    (f * maxScale).toInt().toString(),
                    cx + (r * 0.64f * cos(rad)).toFloat(),
                    cy + (r * 0.64f * sin(rad)).toFloat() + numPaint.textSize * 0.34f,
                    numPaint
                )
            }
        }
        // Odometer box
        val odoRect = RectF(cx - r * 0.38f, cy + r * 0.36f, cx + r * 0.38f, cy + r * 0.56f)
        canvas.drawRoundRect(odoRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0602") })
        canvas.drawRoundRect(odoRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#8A642E") })
        canvas.drawText(
            String.format(Locale.US, "%05.1f", distVal),
            cx, odoRect.centerY() + (r * 0.042f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.125f).coerceIn(12f, 26f)
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#FFD06E")
            }
        )
        // Needle
        val nRad = (start + frac * sweep) * (PI / 180.0)
        canvas.drawLine(
            cx - (r * 0.12f * cos(nRad)).toFloat(), cy - (r * 0.12f * sin(nRad)).toFloat(),
            cx + (r * 0.85f * cos(nRad)).toFloat(), cy + (r * 0.85f * sin(nRad)).toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = (r * 0.042f).coerceIn(5f, 10f); strokeCap = Paint.Cap.ROUND; color = if (speed > speedLimit) Color.parseColor("#FF3B4E") else Color.parseColor("#FF6F2C") }
        )
        canvas.drawCircle(cx, cy, r * 0.095f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        canvas.drawText(unit.label, cx, cy - r * 0.18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD); textSize = (r * 0.11f).coerceIn(11f, 22f); textAlign = Paint.Align.CENTER; color = Color.parseColor("#E6C07B")
        })
    }

    private fun drawWidescreenMinimalDial(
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
        accent: Int
    ) {
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        val arcRect = RectF(cx - r * 0.90f, cy - r * 0.90f, cx + r * 0.90f, cy + r * 0.90f)
        canvas.drawArc(arcRect, 130f, 280f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = (r * 0.075f).coerceIn(8f, 18f); strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#182332")
        })
        if (frac > 0.004f) {
            canvas.drawArc(arcRect, 130f, 280f * frac, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = (r * 0.075f).coerceIn(8f, 18f); strokeCap = Paint.Cap.ROUND; color = accent
            })
        }
        val limRad = (130f + limFrac * 280f) * (PI / 180.0)
        canvas.drawCircle(
            cx + (r * 0.90f * cos(limRad)).toFloat(), cy + (r * 0.90f * sin(limRad)).toFloat(),
            (r * 0.042f).coerceIn(5f, 10f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
        )
        canvas.drawText(
            speed.toInt().toString(),
            cx, cy + r * 0.22f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.78f).coerceIn(48f, 148f)
                textAlign = Paint.Align.CENTER
                color = if (speed > speedLimit) Color.parseColor("#FF5C6C") else Color.WHITE
            }
        )
        canvas.drawText(
            unit.label.uppercase(),
            cx, cy + r * 0.45f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.135f).coerceIn(13f, 26f)
                letterSpacing = 0.18f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#8FA3BA")
            }
        )
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "…"
    }
}
