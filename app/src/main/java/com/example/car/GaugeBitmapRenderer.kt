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
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.data.DriveTelemetry
import com.example.data.DrivingEventType
import com.example.data.GaugeStyle
import com.example.data.NavigationHelper
import com.example.data.RoutePoint
import com.example.data.SpeedUnit
import com.example.data.TripState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object GaugeBitmapRenderer {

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
        c.drawColor(Color.parseColor("#0B0F15"))
        val p1 = Paint().apply { color = Color.parseColor("#161E29") }
        val p2 = Paint().apply { color = Color.parseColor("#111720") }
        val p3 = Paint().apply { color = Color.parseColor("#1C2532") }
        c.drawRect(0f, 0f, 8f, 4f, p1)
        c.drawRect(8f, 4f, 16f, 8f, p1)
        c.drawRect(0f, 8f, 8f, 12f, p2)
        c.drawRect(8f, 12f, 16f, 16f, p2)
        c.drawRect(4f, 4f, 12f, 8f, p3)
        c.drawRect(0f, 12f, 4f, 16f, p3)
        c.drawRect(12f, 12f, 16f, 16f, p3)
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            cachedCarbonShader = it
        }
    }

    fun accentColorFor(style: GaugeStyle): Int = when (style) {
        GaugeStyle.SPORT -> Color.parseColor("#FFD026")
        GaugeStyle.GT_DUAL -> Color.parseColor("#FF3B4E")
        GaugeStyle.TRACK -> Color.parseColor("#FFB020")
        GaugeStyle.HUD -> Color.parseColor("#00D4FF")
        GaugeStyle.RETRO -> Color.parseColor("#FF2E88")
        GaugeStyle.CLASSIC -> Color.parseColor("#FF9F1C")
        GaugeStyle.MINIMAL -> Color.parseColor("#4EA8FF")
    }

    fun renderCockpitGaugeBitmap(
        context: Context,
        telemetry: DriveTelemetry,
        style: GaugeStyle,
        unit: SpeedUnit,
        speedLimit: Int
    ): Bitmap {
        val size = 560
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = size.toFloat()
        val h = size.toFloat()
        val cx = w / 2f
        val cy = h * 0.47f

        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val maxScale = if (unit == SpeedUnit.KMH) 220f else 140f
        val fraction = (speedInt.toFloat() / maxScale).coerceIn(0f, 1f)
        val limitFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        val isOverLimit = speedInt > speedLimit
        val isNearLimit = speedInt >= (speedLimit - 10) && !isOverLimit && speedInt > 0

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bgColorTop = when (style) {
            GaugeStyle.SPORT -> Color.parseColor("#0A1019")
            GaugeStyle.GT_DUAL -> Color.parseColor("#140B10")
            GaugeStyle.TRACK -> Color.parseColor("#10141C")
            GaugeStyle.HUD -> Color.parseColor("#061318")
            GaugeStyle.RETRO -> Color.parseColor("#1A0735")
            GaugeStyle.CLASSIC -> Color.parseColor("#130E08")
            GaugeStyle.MINIMAL -> Color.parseColor("#090E16")
        }
        val bgColorBottom = when (style) {
            GaugeStyle.SPORT -> Color.parseColor("#05080D")
            GaugeStyle.GT_DUAL -> Color.parseColor("#070406")
            GaugeStyle.TRACK -> Color.parseColor("#06080D")
            GaugeStyle.HUD -> Color.parseColor("#030A0E")
            GaugeStyle.RETRO -> Color.parseColor("#090315")
            GaugeStyle.CLASSIC -> Color.parseColor("#080604")
            GaugeStyle.MINIMAL -> Color.parseColor("#060A10")
        }
        bgPaint.shader = LinearGradient(0f, 0f, 0f, h, bgColorTop, bgColorBottom, Shader.TileMode.CLAMP)
        val cardRect = RectF(4f, 4f, w - 4f, h - 4f)
        canvas.drawRoundRect(cardRect, 44f, 44f, bgPaint)

        val baseAccent = when (style) {
            GaugeStyle.SPORT -> Color.parseColor("#00D4FF")
            GaugeStyle.GT_DUAL -> Color.parseColor("#FF3B4E")
            GaugeStyle.TRACK -> Color.parseColor("#FFD026")
            GaugeStyle.HUD -> Color.parseColor("#2EE59D")
            GaugeStyle.RETRO -> Color.parseColor("#FF2E88")
            GaugeStyle.CLASSIC -> Color.parseColor("#FFB020")
            GaugeStyle.MINIMAL -> Color.parseColor("#4EA8FF")
        }
        val activeColor = when {
            isOverLimit -> Color.parseColor("#FF4D5E")
            isNearLimit -> Color.parseColor("#FFB020")
            else -> baseAccent
        }

        // Subtle border frame
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
            color = ColorUtils.setAlphaComponent(activeColor, 85)
        }
        canvas.drawRoundRect(cardRect, 44f, 44f, borderPaint)

        // Dispatch gauge style
        val radius = size * 0.34f
        when (style) {
            GaugeStyle.SPORT -> drawSportDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, isOverLimit)
            GaugeStyle.GT_DUAL -> drawSportDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, isOverLimit)
            GaugeStyle.TRACK -> drawHudDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, telemetry.accelerationMps2)
            GaugeStyle.HUD -> drawHudDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, telemetry.accelerationMps2)
            GaugeStyle.RETRO -> drawMinimalDial(canvas, cx, cy, radius, fraction, limitFrac, activeColor, isOverLimit)
            GaugeStyle.CLASSIC -> drawClassicDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, telemetry.distanceMeters, unit)
            GaugeStyle.MINIMAL -> drawMinimalDial(canvas, cx, cy, radius, fraction, limitFrac, activeColor, isOverLimit)
        }

        // Central digital speed readout
        val dispFont = displayFont(context)
        val monFont = monoFont(context)

        val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = if (style == GaugeStyle.MINIMAL) 136f else 118f
            textAlign = Paint.Align.CENTER
            color = if (isOverLimit) Color.parseColor("#FF5C6C") else Color.parseColor("#F5F8FC")
        }
        val speedBaseline = if (style == GaugeStyle.CLASSIC) cy + 28f else cy + 36f
        canvas.drawText(speedInt.toString(), cx, speedBaseline, speedPaint)

        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 24f
            letterSpacing = 0.14f
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#8FA3BA")
        }
        canvas.drawText(unit.label.uppercase(), cx, speedBaseline + 36f, unitPaint)

        // Top-left style badge
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(baseAccent, 38)
        }
        val styleLabel = style.displayName.uppercase()
        val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 18f
            color = baseAccent
            textAlign = Paint.Align.LEFT
        }
        val styleTextW = labelTextPaint.measureText(styleLabel)
        val badgeRect = RectF(26f, 24f, 26f + styleTextW + 30f, 58f)
        canvas.drawRoundRect(badgeRect, 17f, 17f, badgePaint)
        canvas.drawText(styleLabel, 41f, 47f, labelTextPaint)

        // Top-right Recording or Speed Limit pill
        val isRecording = telemetry.tripState == TripState.RUNNING
        if (isRecording) {
            val recPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#471419")
            }
            val recRect = RectF(w - 134f, 24f, w - 26f, 58f)
            canvas.drawRoundRect(recRect, 17f, 17f, recPaint)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF4D5E") }
            canvas.drawCircle(w - 110f, 41f, 6.5f, dotPaint)
            val recText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#FF6E7A")
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText("KAYIT", w - 95f, 47f, recText)
        } else {
            val limBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isOverLimit) Color.parseColor("#471419") else Color.parseColor("#332308")
            }
            val limStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 2f
                color = if (isOverLimit) Color.parseColor("#FF4D5E") else Color.parseColor("#FFB020")
            }
            val limRect = RectF(w - 150f, 24f, w - 26f, 58f)
            canvas.drawRoundRect(limRect, 17f, 17f, limBg)
            canvas.drawRoundRect(limRect, 17f, 17f, limStroke)
            val limText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = 17f
                color = if (isOverLimit) Color.parseColor("#FF6E7A") else Color.parseColor("#FFD06E")
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("LİM $speedLimit", limRect.centerX(), 47f, limText)
        }

        // Bottom Telemetry Footer Bar
        val footerRect = RectF(26f, h - 94f, w - 26f, h - 24f)
        val footerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#99121A26")
        }
        val footerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.parseColor("#33465E")
        }
        canvas.drawRoundRect(footerRect, 22f, 22f, footerBg)
        canvas.drawRoundRect(footerRect, 22f, 22f, footerBorder)

        val distStr = NavigationHelper.formatDistance(telemetry.distanceMeters, unit)
        val durStr = NavigationHelper.formatDuration(telemetry.elapsedSeconds)
        val slopeStr = String.format(java.util.Locale.US, "%%%+.1f", telemetry.slopePercent)
        val dirStr = telemetry.formattedHeadingCardinal()

        drawFooterStat(canvas, monFont, footerRect.left + 84f, footerRect.centerY(), "MESAFE", distStr, baseAccent)
        drawFooterStat(canvas, monFont, footerRect.centerX() - 48f, footerRect.centerY(), "SÜRE", durStr, Color.parseColor("#E6EEF8"))
        drawFooterStat(canvas, monFont, footerRect.centerX() + 86f, footerRect.centerY(), "EĞİM", slopeStr, if (abs(telemetry.slopePercent) >= 4.5f) Color.parseColor("#FFB020") else Color.parseColor("#2EE59D"))
        drawFooterStat(canvas, monFont, footerRect.right - 56f, footerRect.centerY(), "YÖN", dirStr, Color.parseColor("#E6EEF8"))

        return bitmap
    }

    private fun drawFooterStat(
        canvas: Canvas,
        mono: Typeface,
        centerX: Float,
        centerY: Float,
        label: String,
        value: String,
        valueColor: Int
    ) {
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(mono, Typeface.NORMAL)
            textSize = 14f
            color = Color.parseColor("#7E92A9")
            textAlign = Paint.Align.CENTER
        }
        val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(mono, Typeface.BOLD)
            textSize = 21f
            color = valueColor
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(label, centerX, centerY - 8f, lp)
        canvas.drawText(value, centerX, centerY + 18f, vp)
    }

    private fun drawSportDial(
        canvas: Canvas,
        context: Context,
        cx: Float,
        cy: Float,
        r: Float,
        fraction: Float,
        limitFrac: Float,
        activeColor: Int,
        baseAccent: Int,
        isOverLimit: Boolean
    ) {
        val startAngle = 135f
        val sweepTotal = 270f

        // Radial glow
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r * 1.1f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(activeColor, if (isOverLimit) 72 else 36),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r * 1.1f, glowPaint)

        // Metallic outer bezel
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.parseColor("#243244")
        }
        canvas.drawCircle(cx, cy, r + 24f, bezelPaint)

        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 26f
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#182231")
        }
        canvas.drawArc(arcRect, startAngle, sweepTotal, false, trackPaint)

        // Active sweep arc
        if (fraction > 0.005f) {
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 26f
                strokeCap = Paint.Cap.ROUND
                shader = SweepGradient(
                    cx, cy,
                    intArrayOf(baseAccent, activeColor, Color.parseColor("#FF4D5E"), baseAccent),
                    floatArrayOf(0f, 0.55f, 0.85f, 1f)
                )
            }
            canvas.drawArc(arcRect, startAngle, sweepTotal * fraction, false, arcPaint)
        }

        // Major & minor ticks + numeric labels
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monoFont(context), Typeface.BOLD)
            textSize = 18f
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#7E92A9")
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0..22) {
            val f = i / 22f
            val deg = startAngle + f * sweepTotal
            val rad = deg * (PI / 180.0)
            val isMajor = i % 2 == 0
            val innerR = r - if (isMajor) 40f else 30f
            val outerR = r - 18f
            tickPaint.strokeWidth = if (isMajor) 4f else 2f
            tickPaint.color = if (f <= fraction && fraction > 0.01f) activeColor else Color.parseColor("#42546C")
            canvas.drawLine(
                cx + (innerR * cos(rad)).toFloat(),
                cy + (innerR * sin(rad)).toFloat(),
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                tickPaint
            )
            if (i % 4 == 0) {
                val nr = r - 64f
                val nx = cx + (nr * cos(rad)).toFloat()
                val ny = cy + (nr * sin(rad)).toFloat() + 6f
                canvas.drawText((i * 10).toString(), nx, ny, numPaint)
            }
        }

        // Speed limit marker notch
        val limRad = (startAngle + limitFrac * sweepTotal) * (PI / 180.0)
        val limPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#FFB020")
        }
        canvas.drawLine(
            cx + ((r - 24f) * cos(limRad)).toFloat(),
            cy + ((r - 24f) * sin(limRad)).toFloat(),
            cx + ((r + 22f) * cos(limRad)).toFloat(),
            cy + ((r + 22f) * sin(limRad)).toFloat(),
            limPaint
        )

        // Glowing needle pointer tip at active arc head
        val needleRad = (startAngle + fraction * sweepTotal) * (PI / 180.0)
        val tipR = r + 2f
        val baseR = r - 48f
        val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }
        canvas.drawLine(
            cx + (baseR * cos(needleRad)).toFloat(),
            cy + (baseR * sin(needleRad)).toFloat(),
            cx + (tipR * cos(needleRad)).toFloat(),
            cy + (tipR * sin(needleRad)).toFloat(),
            needlePaint
        )
        val dotGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(activeColor, 110)
        }
        canvas.drawCircle(
            cx + (r * cos(needleRad)).toFloat(),
            cy + (r * sin(needleRad)).toFloat(),
            17f,
            dotGlow
        )
        canvas.drawCircle(
            cx + (r * cos(needleRad)).toFloat(),
            cy + (r * sin(needleRad)).toFloat(),
            7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )
    }

    private fun drawHudDial(
        canvas: Canvas,
        context: Context,
        cx: Float,
        cy: Float,
        r: Float,
        fraction: Float,
        limitFrac: Float,
        activeColor: Int,
        baseAccent: Int,
        accelMps2: Float
    ) {
        // Subtle radar grid lines
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(baseAccent, 26)
            strokeWidth = 1.5f
        }
        canvas.drawLine(cx - r - 30f, cy, cx + r + 30f, cy, gridPaint)
        canvas.drawLine(cx, cy - r - 18f, cx, cy + r + 10f, gridPaint)
        gridPaint.pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
        canvas.drawCircle(cx, cy, r - 42f, gridPaint)
        canvas.drawCircle(cx, cy, r + 24f, gridPaint)

        // Segmented radial bars
        val startAngle = 140f
        val sweepTotal = 260f
        val segments = 32
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 11f
            strokeCap = Paint.Cap.BUTT
        }
        for (i in 0 until segments) {
            val f = i.toFloat() / (segments - 1)
            val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
            val isLit = f <= fraction && fraction > 0.01f
            val innerR = r - if (i % 4 == 0) 26f else 18f
            val outerR = r + if (i % 4 == 0) 14f else 10f
            segPaint.color = when {
                !isLit -> Color.parseColor("#132A30")
                f >= limitFrac -> Color.parseColor("#FF4D5E")
                f >= limitFrac * 0.85f -> Color.parseColor("#FFB020")
                else -> activeColor
            }
            canvas.drawLine(
                cx + (innerR * cos(rad)).toFloat(),
                cy + (innerR * sin(rad)).toFloat(),
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                segPaint
            )
        }

        // G-force / acceleration horizontal bar below unit
        val barW = 190f
        val barTop = cy + 104f
        val barRect = RectF(cx - barW / 2f, barTop, cx + barW / 2f, barTop + 14f)
        canvas.drawRoundRect(barRect, 7f, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#132A30") })
        val normG = (accelMps2 / 4.5f).coerceIn(-1f, 1f)
        val fillColor = if (normG >= 0) Color.parseColor("#2EE59D") else Color.parseColor("#FF5C6C")
        val fillLeft = if (normG >= 0) cx else cx + normG * (barW / 2f)
        val fillRight = if (normG >= 0) cx + normG * (barW / 2f) else cx
        canvas.drawRoundRect(RectF(fillLeft, barTop, fillRight, barTop + 14f), 7f, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })

        val gLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monoFont(context), Typeface.BOLD)
            textSize = 15f
            color = Color.parseColor("#73A69B")
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(String.format(java.util.Locale.US, "İVME %+.1f m/s²", accelMps2), cx, barTop + 34f, gLabel)
    }

    private fun drawClassicDial(
        canvas: Canvas,
        context: Context,
        cx: Float,
        cy: Float,
        r: Float,
        fraction: Float,
        limitFrac: Float,
        activeColor: Int,
        baseAccent: Int,
        distanceMeters: Double,
        unit: SpeedUnit
    ) {
        val startAngle = 135f
        val sweepTotal = 270f

        // Warm amber vintage glow
        canvas.drawCircle(
            cx, cy, r + 24f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r + 24f,
                    intArrayOf(Color.parseColor("#2A1D0D"), Color.parseColor("#0E0A06")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Outer bronze ring
        canvas.drawCircle(
            cx, cy, r + 24f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 10f
                color = Color.parseColor("#7D5A2A")
            }
        )
        canvas.drawCircle(
            cx, cy, r + 14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(baseAccent, 120)
            }
        )

        // Classic amber radial ticks & big numbers
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(displayFont(context), Typeface.BOLD)
            textSize = 20f
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#E6C07B")
        }
        for (i in 0..22) {
            val f = i / 22f
            val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
            val isMajor = i % 2 == 0
            val innerR = r - if (isMajor) 28f else 18f
            val outerR = r + 6f
            tickPaint.strokeWidth = if (isMajor) 5f else 2.5f
            tickPaint.color = when {
                f >= limitFrac -> Color.parseColor("#FF5C6C")
                isMajor -> Color.parseColor("#FFB020")
                else -> Color.parseColor("#8A6838")
            }
            canvas.drawLine(
                cx + (innerR * cos(rad)).toFloat(),
                cy + (innerR * sin(rad)).toFloat(),
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                tickPaint
            )
            if (i % 4 == 0) {
                val nr = r - 52f
                canvas.drawText((i * 10).toString(), cx + (nr * cos(rad)).toFloat(), cy + (nr * sin(rad)).toFloat() + 7f, numPaint)
            }
        }

        // Vintage orange needle
        val needleRad = (startAngle + fraction * sweepTotal) * (PI / 180.0)
        val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
            color = if (activeColor == Color.parseColor("#FF4D5E")) activeColor else Color.parseColor("#FF6F2C")
        }
        canvas.drawLine(
            cx + ((r - 68f) * cos(needleRad)).toFloat(),
            cy + ((r - 68f) * sin(needleRad)).toFloat(),
            cx + ((r + 6f) * cos(needleRad)).toFloat(),
            cy + ((r + 6f) * sin(needleRad)).toFloat(),
            needlePaint
        )

        // Odometer box
        val odoRect = RectF(cx - 76f, cy + 96f, cx + 76f, cy + 132f)
        canvas.drawRoundRect(odoRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0704") })
        canvas.drawRoundRect(odoRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#7D5A2A")
        })
        val odoText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monoFont(context), Typeface.BOLD)
            textSize = 20f
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#FFD06E")
        }
        val distVal = distanceMeters * unit.distanceFactorFromMeters
        canvas.drawText(String.format(java.util.Locale.US, "%05.1f", distVal), cx, odoRect.centerY() + 7f, odoText)
    }

    private fun drawMinimalDial(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        fraction: Float,
        limitFrac: Float,
        activeColor: Int,
        isOverLimit: Boolean
    ) {
        // Ultra-clean faint halo
        canvas.drawCircle(
            cx, cy, r + 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r + 10f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(activeColor, if (isOverLimit) 60 else 28),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )

        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(
            arcRect, 130f, 280f, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeCap = Paint.Cap.ROUND
                color = Color.parseColor("#182230")
            }
        )
        if (fraction > 0.005f) {
            canvas.drawArc(
                arcRect, 130f, 280f * fraction, false,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 14f
                    strokeCap = Paint.Cap.ROUND
                    color = activeColor
                }
            )
        }
        // Subtle limit dot
        val limRad = (130f + limitFrac * 280f) * (PI / 180.0)
        canvas.drawCircle(
            cx + (r * cos(limRad)).toFloat(),
            cy + (r * sin(limRad)).toFloat(),
            6.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
        )
    }

    fun renderGaugeSelectionCard(
        context: Context,
        telemetry: DriveTelemetry,
        style: GaugeStyle,
        unit: SpeedUnit,
        speedLimit: Int,
        isSelected: Boolean
    ): Bitmap {
        val w = 480
        val h = 300
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val accent = accentColorFor(style)
        val monFont = monoFont(context)
        val dispFont = displayFont(context)

        val outerRect = RectF(4f, 4f, wf - 4f, hf - 4f)
        val corner = 30f

        // Carbon outer shell
        canvas.drawRoundRect(outerRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = carbonShader()
        })

        // Clip rounded inner preview rendered from WidescreenClusterRenderer
        val previewInset = 10f
        val innerRect = RectF(previewInset, previewInset, wf - previewInset, hf - previewInset)
        val preview = WidescreenClusterRenderer.renderPreviewBitmap(
            context = context,
            telemetry = telemetry,
            style = style,
            unit = unit,
            speedLimit = speedLimit,
            width = (wf - previewInset * 2).toInt(),
            height = (hf - previewInset * 2).toInt()
        )
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(innerRect, corner - 6f, corner - 6f, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(preview, previewInset, previewInset, Paint(Paint.FILTER_BITMAP_FLAG))

        // Subtle vignette edge sheen so border reads super crisp
        canvas.drawRect(
            innerRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, innerRect.top, 0f, innerRect.bottom,
                    intArrayOf(
                        Color.parseColor("#33000000"),
                        Color.TRANSPARENT,
                        Color.parseColor("#55000000")
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.restore()

        // Glowing border ring
        if (isSelected) {
            canvas.drawRoundRect(
                outerRect, corner, corner,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 10f
                    color = ColorUtils.setAlphaComponent(accent, 95)
                }
            )
        }
        canvas.drawRoundRect(
            outerRect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = if (isSelected) 4.5f else 2.5f
                shader = LinearGradient(
                    0f, 0f, wf, hf,
                    if (isSelected) accent else ColorUtils.setAlphaComponent(accent, 115),
                    if (isSelected) ColorUtils.blendARGB(accent, Color.WHITE, 0.25f) else Color.parseColor("#2A3648"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Bottom-left style tag pill
        val tagText = style.displayName.uppercase()
        val tagTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(dispFont, Typeface.BOLD)
            textSize = 16f
            color = if (isSelected) Color.parseColor("#081018") else Color.parseColor("#E6EEF8")
            letterSpacing = 0.06f
        }
        val tw = tagTextPaint.measureText(tagText)
        val tagRect = RectF(22f, hf - 50f, 22f + tw + 26f, hf - 20f)
        canvas.drawRoundRect(
            tagRect, 15f, 15f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isSelected) accent else Color.parseColor("#CC0E1520")
            }
        )
        canvas.drawText(tagText, tagRect.left + 13f, tagRect.centerY() + 6f, tagTextPaint)

        // Top-right AKTİF pill when selected
        if (isSelected) {
            val badgeText = "✓ AKTİF"
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = 16f
                color = Color.parseColor("#081018")
                textAlign = Paint.Align.CENTER
            }
            val bw = bp.measureText(badgeText) + 28f
            val br = RectF(wf - bw - 20f, 20f, wf - 20f, 52f)
            canvas.drawRoundRect(br, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
            canvas.drawText(badgeText, br.centerX(), br.centerY() + 6f, bp)
        }

        return bitmap
    }

    fun renderRouteBitmap(
        context: Context,
        points: List<RoutePoint>,
        distanceMeters: Double,
        durationSeconds: Long,
        maxSpeedMps: Float,
        unit: SpeedUnit,
        isLiveRecording: Boolean = false,
        accentOverride: Int? = null
    ): Bitmap {
        val w = 640
        val h = 480
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val monFont = monoFont(context)
        val dispFont = displayFont(context)
        val accent = accentOverride ?: if (isLiveRecording) Color.parseColor("#FF4D5E") else Color.parseColor("#00D4FF")

        val frame = RectF(4f, 4f, wf - 4f, hf - 4f)
        // Carbon-fiber background with subtle radial ambient glow
        canvas.drawRoundRect(frame, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })
        canvas.drawRoundRect(
            frame, 36f, 36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    wf * 0.5f, hf * 0.44f, wf * 0.56f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, 34),
                        Color.parseColor("#66070B12"),
                        Color.parseColor("#CC05080D")
                    ),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Metallic gradient frame border
        canvas.drawRoundRect(
            frame, 36f, 36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                shader = LinearGradient(
                    0f, 0f, wf, hf,
                    ColorUtils.setAlphaComponent(accent, 195),
                    Color.parseColor("#2A3A4E"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Subtle tactical dashed radar grid
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(Color.parseColor("#3B5570"), 48)
            strokeWidth = 1.4f
            pathEffect = DashPathEffect(floatArrayOf(6f, 8f), 0f)
        }
        var gx = 64f
        while (gx < wf - 32f) {
            canvas.drawLine(gx, 66f, gx, hf - 98f, gridPaint)
            gx += 76f
        }
        var gy = 76f
        while (gy < hf - 98f) {
            canvas.drawLine(28f, gy, wf - 28f, gy, gridPaint)
            gy += 72f
        }

        // Top-left frosted status pill
        val badgeText = if (isLiveRecording) "CANLI ROTA İZİ" else "KAYITLI ROTA"
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 17f
            color = if (isLiveRecording) Color.parseColor("#FF7A86") else Color.parseColor("#7CEAFF")
            letterSpacing = 0.05f
        }
        val pillW = badgePaint.measureText(badgeText) + 46f
        val statusPill = RectF(24f, 20f, 24f + pillW, 56f)
        canvas.drawRoundRect(statusPill, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CC0E1520") })
        canvas.drawRoundRect(statusPill, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = ColorUtils.setAlphaComponent(accent, 145)
        })
        canvas.drawCircle(statusPill.left + 20f, statusPill.centerY(), 5.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        canvas.drawText(badgeText, statusPill.left + 34f, statusPill.centerY() + 6f, badgePaint)

        // Top-right north compass pill
        val nPill = RectF(wf - 92f, 20f, wf - 24f, 56f)
        canvas.drawRoundRect(nPill, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CC0E1520") })
        canvas.drawRoundRect(nPill, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.parseColor("#33465E")
        })
        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 17f
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#CBD6E6")
        }
        canvas.drawText("K ▲", nPill.centerX(), nPill.centerY() + 6f, nPaint)

        val mapRect = RectF(24f, 64f, wf - 24f, hf - 102f)
        val mapClip = Path().apply { addRoundRect(mapRect, 20f, 20f, Path.Direction.CW) }
        // Draw real bright street map tiles if cached in MapTileCache
        val viewport = com.example.data.MapTileCache.computeFitViewport(
            points = points,
            widthPx = mapRect.width(),
            heightPx = mapRect.height(),
            paddingPx = 36f
        )
        var drewAnyTile = false
        canvas.save()
        canvas.clipPath(mapClip)
        canvas.drawRect(mapRect, Paint().apply { color = Color.parseColor("#E8ECEF") })
        if (viewport != null) {
            val tileSize = viewport.tileSizePx.toFloat()
            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
            for ((key, tx, ty) in viewport.visibleTiles(mapRect.width(), mapRect.height())) {
                val tileBmp = com.example.data.MapTileCache.getCachedBitmap(context, key)
                if (tileBmp != null) {
                    val dst = RectF(
                        mapRect.left + tx,
                        mapRect.top + ty,
                        mapRect.left + tx + tileSize + 1f,
                        mapRect.top + ty + tileSize + 1f
                    )
                    canvas.drawBitmap(tileBmp, null, dst, tilePaint)
                    drewAnyTile = true
                }
            }
        }
        if (!drewAnyTile) {
            val gridPaint = Paint().apply { color = Color.parseColor("#D3DCE6"); strokeWidth = 1.5f }
            var gx = mapRect.left + 36f
            while (gx < mapRect.right) {
                canvas.drawLine(gx, mapRect.top, gx, mapRect.bottom, gridPaint)
                gx += 36f
            }
            var gy = mapRect.top + 36f
            while (gy < mapRect.bottom) {
                canvas.drawLine(mapRect.left, gy, mapRect.right, gy, gridPaint)
                gy += 36f
            }
        }
        canvas.restore()

        if (points.size < 2) {
            // Concentric radar rings empty state
            val cx = mapRect.centerX()
            val cy = mapRect.centerY() - 10f
            val pinColor = if (isLiveRecording) Color.parseColor("#DC2626") else Color.parseColor("#0284C7")
            listOf(96f, 62f).forEachIndexed { idx, rad ->
                canvas.drawCircle(
                    cx, cy, rad,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 2.5f
                        color = ColorUtils.setAlphaComponent(pinColor, if (idx == 0) 90 else 150)
                        if (idx == 0) pathEffect = DashPathEffect(floatArrayOf(12f, 9f), 0f)
                    }
                )
            }
            canvas.drawCircle(cx, cy, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(pinColor, 55) })
            canvas.drawCircle(cx, cy, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pinColor })
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = 23f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#1E293B")
            }
            canvas.drawText(
                if (isLiveRecording) "Hareket ettikçe yol izi çizilir" else "Bu kayıtta yeterli GPS noktası yok",
                cx,
                cy + 132f,
                emptyPaint
            )
        } else {
            val projBounds = RectF(mapRect.left + 20f, mapRect.top + 14f, mapRect.right - 20f, mapRect.bottom - 14f)
            drawProjectedRoute(
                canvas = canvas,
                points = points,
                bounds = projBounds,
                maxSpeedMps = maxSpeedMps,
                strokeWidth = 10f,
                drawLabels = true,
                viewport = if (drewAnyTile) viewport else null,
                mapRectForViewport = mapRect
            )
        }

        // Sleek dark-glass bottom telemetry footer bar with dividers
        val footer = RectF(22f, hf - 88f, wf - 22f, hf - 20f)
        canvas.drawRoundRect(footer, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                footer.left, footer.top, footer.left, footer.bottom,
                Color.parseColor("#E6131C28"),
                Color.parseColor("#E60B1018"),
                Shader.TileMode.CLAMP
            )
        })
        canvas.drawRoundRect(footer, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = Color.parseColor("#2B3B50")
        })
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2B3B50")
            strokeWidth = 1.5f
        }
        val thirdW = footer.width() / 3f
        canvas.drawLine(footer.left + thirdW, footer.top + 16f, footer.left + thirdW, footer.bottom - 16f, divPaint)
        canvas.drawLine(footer.left + thirdW * 2f, footer.top + 16f, footer.left + thirdW * 2f, footer.bottom - 16f, divPaint)

        drawFooterStat(canvas, monFont, footer.left + thirdW * 0.5f, footer.centerY(), "MESAFE", NavigationHelper.formatDistance(distanceMeters, unit), Color.parseColor("#00D4FF"))
        drawFooterStat(canvas, monFont, footer.left + thirdW * 1.5f, footer.centerY(), "SÜRE", NavigationHelper.formatDurationMinutesTr(durationSeconds), Color.parseColor("#F5F8FC"))
        val maxStr = "${NavigationHelper.formatSpeedInt(maxSpeedMps, unit)} ${unit.label}"
        drawFooterStat(canvas, monFont, footer.left + thirdW * 2.5f, footer.centerY(), "EN YÜKSEK", maxStr, Color.parseColor("#FFD026"))

        return bitmap
    }

    fun renderRouteThumbnail(
        points: List<RoutePoint>,
        accentColor: Int = Color.parseColor("#00D4FF"),
        distanceBadge: String? = null
    ): Bitmap {
        val size = 160
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val rect = RectF(4f, 4f, f - 4f, f - 4f)

        // Carbon-fiber squircle with soft corner radial glow
        canvas.drawRoundRect(rect, 30f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })
        canvas.drawRoundRect(
            rect, 30f, 30f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    f * 0.25f, f * 0.2f, f * 0.9f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accentColor, 48),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            rect, 30f, 30f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                shader = LinearGradient(
                    0f, 0f, f, f,
                    ColorUtils.setAlphaComponent(accentColor, 180),
                    Color.parseColor("#2A394D"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        val routeBounds = if (!distanceBadge.isNullOrBlank()) {
            RectF(22f, 20f, f - 22f, f - 46f)
        } else {
            RectF(22f, 22f, f - 22f, f - 22f)
        }

        if (points.size >= 2) {
            drawProjectedRoute(canvas, points, routeBounds, points.maxOf { it.speedMps }, strokeWidth = 6.5f, drawLabels = false)
        } else {
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(accentColor, 165)
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(36f, routeBounds.bottom - 14f, 124f, routeBounds.top + 16f, line)
            canvas.drawCircle(36f, routeBounds.bottom - 14f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2EE59D") })
            canvas.drawCircle(124f, routeBounds.top + 16f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        }

        // Overlaid frosted distance badge pill
        if (!distanceBadge.isNullOrBlank()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#F5F8FC")
                textAlign = Paint.Align.CENTER
            }
            val pw = max(72f, tp.measureText(distanceBadge) + 20f).coerceAtMost(f - 28f)
            val pill = RectF(f - pw - 14f, f - 40f, f - 14f, f - 12f)
            canvas.drawRoundRect(pill, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E6101722") })
            canvas.drawRoundRect(pill, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = ColorUtils.setAlphaComponent(accentColor, 160)
            })
            canvas.drawText(distanceBadge, pill.centerX(), pill.centerY() + 6.5f, tp)
        }
        return bitmap
    }

    private fun drawProjectedRoute(
        canvas: Canvas,
        points: List<RoutePoint>,
        bounds: RectF,
        maxSpeedMps: Float,
        strokeWidth: Float,
        drawLabels: Boolean,
        viewport: com.example.data.MapViewport? = null,
        mapRectForViewport: RectF? = null
    ) {
        val screenPts: List<Pair<Float, Float>> = if (viewport != null && mapRectForViewport != null) {
            points.map { p ->
                val (sx, sy) = viewport.projectToScreen(p.lat, p.lng, mapRectForViewport.width(), mapRectForViewport.height())
                (mapRectForViewport.left + sx) to (mapRectForViewport.top + sy)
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
            val scaleX = bounds.width() / lngSpan
            val scaleY = bounds.height() / latSpan
            val scale = min(scaleX, scaleY)
            val offsetX = bounds.left + (bounds.width() - (lngSpan * scale).toFloat()) / 2f
            val offsetY = bounds.top + (bounds.height() - (latSpan * scale).toFloat()) / 2f
            points.map { p ->
                (offsetX + ((p.lng - minLng) * scale).toFloat()) to (offsetY + ((maxLat - p.lat) * scale).toFloat())
            }
        }

        val fullPath = Path()
        screenPts.forEachIndexed { idx, (x, y) ->
            if (idx == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
        }
        // Dark shadow + crisp white casing so route pops clearly over real bright streets
        canvas.drawPath(
            fullPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 2.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#550F172A")
            }
        )
        canvas.drawPath(
            fullPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 1.9f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#F0FFFFFF")
            }
        )

        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val peak = max(maxSpeedMps, 12f)
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val speedFrac = (((a.speedMps + b.speedMps) / 2f) / peak).coerceIn(0f, 1f)
            segPaint.color = when {
                speedFrac < 0.35f -> Color.parseColor("#059669")
                speedFrac < 0.70f -> Color.parseColor("#0284C7")
                speedFrac < 0.90f -> Color.parseColor("#D97706")
                else -> Color.parseColor("#DC2626")
            }
            val (ax, ay) = screenPts[i]
            val (bx, by) = screenPts[i + 1]
            canvas.drawLine(ax, ay, bx, by, segPaint)
        }

        val (sx, sy) = screenPts.first()
        val (ex, ey) = screenPts.last()

        canvas.drawCircle(sx, sy, strokeWidth * 1.65f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawCircle(sx, sy, strokeWidth * 1.15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#059669") })
        canvas.drawCircle(sx, sy, strokeWidth * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        canvas.drawCircle(ex, ey, strokeWidth * 1.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawCircle(ex, ey, strokeWidth * 1.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") })
        canvas.drawCircle(ex, ey, strokeWidth * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        if (drawLabels) {
            drawMapTagPill(canvas, sx + 14f, sy - 13f, "BAŞ", Color.parseColor("#059669"))
            drawMapTagPill(canvas, ex + 14f, ey - 13f, "SON", Color.parseColor("#DC2626"))
        }
    }

    private fun drawMapTagPill(canvas: Canvas, x: Float, y: Float, text: String, accent: Int) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = 14f
            color = Color.WHITE
        }
        val tw = tp.measureText(text)
        val safeX = x.coerceIn(16f, canvas.width - tw - 30f)
        val safeY = y.coerceIn(66f, canvas.height - 122f)
        val pill = RectF(safeX, safeY, safeX + tw + 16f, safeY + 26f)
        canvas.drawRoundRect(pill, 13f, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DD0C131E") })
        canvas.drawRoundRect(pill, 13f, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = accent
        })
        canvas.drawText(text, pill.left + 8f, pill.centerY() + 5f, tp)
    }

    fun renderMenuTileBitmap(
        context: Context,
        @DrawableRes iconRes: Int,
        accentHex: String,
        badgeLabel: String? = null
    ): Bitmap {
        val size = 240
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val accent = Color.parseColor(accentHex)

        val rect = RectF(10f, 10f, f - 10f, f - 10f)
        val corner = 48f

        // Carbon-fiber base squircle
        canvas.drawRoundRect(rect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })

        // Top-left diagonal ambient accent sheen
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, f, f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, 58),
                        ColorUtils.setAlphaComponent(accent, 14),
                        Color.parseColor("#8805080E")
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Metallic outer gradient bevel border
        canvas.drawRoundRect(
            rect, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4.5f
                shader = LinearGradient(
                    0f, 0f, f, f,
                    ColorUtils.setAlphaComponent(accent, 220),
                    Color.parseColor("#2A394D"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Subtle inner glass lip
        val innerRect = RectF(18f, 18f, f - 18f, f - 18f)
        canvas.drawRoundRect(
            innerRect, corner - 8f, corner - 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
                color = ColorUtils.setAlphaComponent(Color.WHITE, 26)
            }
        )

        // Top-left sleek accent indicator bar
        canvas.drawRoundRect(
            RectF(36f, 34f, 68f, 41f),
            3.5f, 3.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        )

        // Multi-layer radial halo behind icon
        val cx = f / 2f
        val cy = f / 2f + 4f
        canvas.drawCircle(
            cx, cy, 78f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, 78f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, 82),
                        ColorUtils.setAlphaComponent(accent, 20),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawCircle(
            cx, cy, 52f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(accent, 110)
            }
        )

        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(ColorUtils.blendARGB(accent, Color.WHITE, 0.25f))
            val iconHalf = 40
            val ix = cx.toInt()
            val iy = cy.toInt()
            drawable.setBounds(ix - iconHalf, iy - iconHalf, ix + iconHalf, iy + iconHalf)
            drawable.draw(canvas)
        }

        if (!badgeLabel.isNullOrBlank()) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monoFont(context), Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#081018")
                textAlign = Paint.Align.CENTER
            }
            val bw = max(48f, textPaint.measureText(badgeLabel) + 24f)
            val bRect = RectF(f - bw - 22f, 22f, f - 22f, 54f)
            canvas.drawRoundRect(bRect, 16f, 16f, bp)
            canvas.drawText(badgeLabel, bRect.centerX(), bRect.centerY() + 6.5f, textPaint)
        }
        return bitmap
    }

    fun renderRowIconBadge(
        context: Context,
        @DrawableRes iconRes: Int,
        accentHex: String
    ): Bitmap {
        val size = 160
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val accent = Color.parseColor(accentHex)
        val rect = RectF(8f, 8f, f - 8f, f - 8f)

        canvas.drawRoundRect(rect, 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })
        canvas.drawRoundRect(
            rect, 34f, 34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    f * 0.5f, f * 0.45f, f * 0.65f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, 62),
                        Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            rect, 34f, 34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                shader = LinearGradient(
                    0f, 0f, f, f,
                    ColorUtils.setAlphaComponent(accent, 210),
                    Color.parseColor("#2A3A4E"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(ColorUtils.blendARGB(accent, Color.WHITE, 0.2f))
            val half = 34
            val c = size / 2
            drawable.setBounds(c - half, c - half, c + half, c + half)
            drawable.draw(canvas)
        }
        return bitmap
    }

    fun renderAssistantCardBitmap(
        context: Context,
        eventType: DrivingEventType?,
        speedInt: Int,
        unitLabel: String,
        slopePercent: Float,
        gaugeStyle: GaugeStyle = GaugeStyle.SPORT
    ): Bitmap {
        val size = 500
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val cx = f / 2f
        val cy = f * 0.41f
        val accent = accentColorFor(gaugeStyle)
        val accentBright = ColorUtils.blendARGB(accent, Color.WHITE, 0.35f)
        val accentDeep = ColorUtils.blendARGB(accent, Color.BLACK, 0.45f)

        val rect = RectF(6f, 6f, f - 6f, f - 6f)
        canvas.drawRoundRect(rect, 44f, 44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = carbonShader() })
        canvas.drawRoundRect(
            rect, 44f, 44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, f * 0.62f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, 52),
                        Color.parseColor("#44070B12"),
                        Color.parseColor("#CC05080D")
                    ),
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            rect, 44f, 44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                shader = LinearGradient(
                    0f, 0f, f, f,
                    ColorUtils.setAlphaComponent(accent, 210),
                    Color.parseColor("#2A394D"),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Concentric glowing radar rings themed by active GaugeStyle
        canvas.drawCircle(
            cx, cy, 152f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(accent, 60)
                pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
            }
        )
        val radii = listOf(140f, 108f, 78f)
        val alphas = listOf(22, 42, 78)
        radii.forEachIndexed { idx, r ->
            canvas.drawCircle(
                cx, cy, r,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(accent, alphas[idx])
                }
            )
        }
        // Metallic outer orb ring
        canvas.drawCircle(
            cx, cy, 64f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = accentBright
            }
        )
        canvas.drawCircle(
            cx, cy, 58f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy - 12f, 64f,
                    intArrayOf(accentBright, accent, accentDeep),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Crisp soundwave bars inside orb
        val barHeights = listOf(16f, 34f, 48f, 28f, 42f, 18f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#081018")
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
        }
        val startX = cx - ((barHeights.size - 1) * 14f) / 2f
        barHeights.forEachIndexed { i, h ->
            val x = startX + i * 14f
            canvas.drawLine(x, cy - h / 2f, x, cy + h / 2f, barPaint)
        }

        val disp = displayFont(context)
        val mono = monoFont(context)
        val title = eventType?.titleTr ?: "Sesli Bildirim"
        canvas.drawText(
            title,
            cx,
            f - 108f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(disp, Typeface.BOLD)
                textSize = 31f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#F5F8FC")
            }
        )

        // Frosted telemetry pill at bottom
        val pillText = "$speedInt $unitLabel  ·  Eğim ${String.format(java.util.Locale.US, "%%%+.1f", slopePercent)}"
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(mono, Typeface.BOLD)
            textSize = 19f
            textAlign = Paint.Align.CENTER
            color = accentBright
        }
        val pw = pillTextPaint.measureText(pillText) + 48f
        val pill = RectF(cx - pw / 2f, f - 78f, cx + pw / 2f, f - 34f)
        canvas.drawRoundRect(pill, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DD0E1520") })
        canvas.drawRoundRect(pill, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = ColorUtils.setAlphaComponent(accent, 140)
        })
        canvas.drawText(pillText, cx, pill.centerY() + 7f, pillTextPaint)
        return bitmap
    }
}
