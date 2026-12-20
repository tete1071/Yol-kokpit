package com.example.car

import android.content.Context
import android.graphics.Bitmap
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
            GaugeStyle.HUD -> Color.parseColor("#061318")
            GaugeStyle.CLASSIC -> Color.parseColor("#130E08")
            GaugeStyle.MINIMAL -> Color.parseColor("#090E16")
        }
        val bgColorBottom = when (style) {
            GaugeStyle.SPORT -> Color.parseColor("#05080D")
            GaugeStyle.HUD -> Color.parseColor("#030A0E")
            GaugeStyle.CLASSIC -> Color.parseColor("#080604")
            GaugeStyle.MINIMAL -> Color.parseColor("#060A10")
        }
        bgPaint.shader = LinearGradient(0f, 0f, 0f, h, bgColorTop, bgColorBottom, Shader.TileMode.CLAMP)
        val cardRect = RectF(4f, 4f, w - 4f, h - 4f)
        canvas.drawRoundRect(cardRect, 44f, 44f, bgPaint)

        val baseAccent = when (style) {
            GaugeStyle.SPORT -> Color.parseColor("#00D4FF")
            GaugeStyle.HUD -> Color.parseColor("#2EE59D")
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
            GaugeStyle.HUD -> drawHudDial(canvas, context, cx, cy, radius, fraction, limitFrac, activeColor, baseAccent, telemetry.accelerationMps2)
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

    fun renderRouteBitmap(
        context: Context,
        points: List<RoutePoint>,
        distanceMeters: Double,
        durationSeconds: Long,
        maxSpeedMps: Float,
        unit: SpeedUnit,
        isLiveRecording: Boolean = false
    ): Bitmap {
        val w = 640
        val h = 480
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val monFont = monoFont(context)
        val dispFont = displayFont(context)

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, hf,
                Color.parseColor("#0A111B"),
                Color.parseColor("#050910"),
                Shader.TileMode.CLAMP
            )
        }
        val frame = RectF(4f, 4f, wf - 4f, hf - 4f)
        canvas.drawRoundRect(frame, 34f, 34f, bgPaint)
        canvas.drawRoundRect(
            frame, 34f, 34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = Color.parseColor(if (isLiveRecording) "#FF4D5E" else "#23405A")
            }
        )

        // Radar grid
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#182738")
            strokeWidth = 1.5f
        }
        var gx = 48f
        while (gx < wf) {
            canvas.drawLine(gx, 20f, gx, hf - 90f, gridPaint)
            gx += 64f
        }
        var gy = 48f
        while (gy < hf - 90f) {
            canvas.drawLine(20f, gy, wf - 20f, gy, gridPaint)
            gy += 64f
        }

        // Top badge
        val badgeText = if (isLiveRecording) "CANLI ROTA İZİ" else "KAYITLI ROTA"
        val badgeColor = if (isLiveRecording) Color.parseColor("#FF5C6C") else Color.parseColor("#00D4FF")
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 18f
            color = badgeColor
        }
        canvas.drawText(badgeText, 30f, 42f, badgePaint)

        // North marker
        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(monFont, Typeface.BOLD)
            textSize = 18f
            textAlign = Paint.Align.RIGHT
            color = Color.parseColor("#8FA3BA")
        }
        canvas.drawText("K ▲", wf - 30f, 42f, nPaint)

        val mapRect = RectF(48f, 64f, wf - 48f, hf - 108f)
        if (points.size < 2) {
            // Clean empty state graphic
            canvas.drawCircle(
                mapRect.centerX(), mapRect.centerY(), 58f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                    color = Color.parseColor("#2A445E")
                    pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
                }
            )
            canvas.drawCircle(
                mapRect.centerX(), mapRect.centerY(), 11f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00D4FF") }
            )
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = 24f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#CBD6E6")
            }
            canvas.drawText(
                if (isLiveRecording) "Hareket ettikçe yol izi çizilir" else "Bu kayıtta GPS noktası az",
                mapRect.centerX(),
                mapRect.centerY() + 94f,
                emptyPaint
            )
        } else {
            drawProjectedRoute(canvas, points, mapRect, maxSpeedMps, strokeWidth = 10f, drawLabels = true)
        }

        // Bottom metrics bar
        val footer = RectF(24f, hf - 82f, wf - 24f, hf - 20f)
        canvas.drawRoundRect(footer, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B0121B28") })
        drawFooterStat(canvas, monFont, footer.left + 96f, footer.centerY(), "MESAFE", NavigationHelper.formatDistance(distanceMeters, unit), Color.parseColor("#00D4FF"))
        drawFooterStat(canvas, monFont, footer.centerX(), footer.centerY(), "SÜRE", NavigationHelper.formatDuration(durationSeconds), Color.parseColor("#F0F5FC"))
        val maxStr = "${NavigationHelper.formatSpeedInt(maxSpeedMps, unit)} ${unit.label}"
        drawFooterStat(canvas, monFont, footer.right - 96f, footer.centerY(), "MAKS", maxStr, Color.parseColor("#FFB020"))

        return bitmap
    }

    fun renderRouteThumbnail(points: List<RoutePoint>, accentColor: Int = Color.parseColor("#00D4FF")): Bitmap {
        val size = 160
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val rect = RectF(4f, 4f, f - 4f, f - 4f)
        canvas.drawRoundRect(rect, 30f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F1824") })
        canvas.drawRoundRect(rect, 30f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = ColorUtils.setAlphaComponent(accentColor, 110)
        })
        if (points.size >= 2) {
            drawProjectedRoute(canvas, points, RectF(24f, 24f, f - 24f, f - 24f), points.maxOf { it.speedMps }, strokeWidth = 7f, drawLabels = false)
        } else {
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(accentColor, 130)
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(38f, 110f, 122f, 52f, line)
            canvas.drawCircle(38f, 110f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2EE59D") })
            canvas.drawCircle(122f, 52f, 9f, dot)
        }
        return bitmap
    }

    private fun drawProjectedRoute(
        canvas: Canvas,
        points: List<RoutePoint>,
        bounds: RectF,
        maxSpeedMps: Float,
        strokeWidth: Float,
        drawLabels: Boolean
    ) {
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

        fun toX(lng: Double): Float = offsetX + ((lng - minLng) * scale).toFloat()
        fun toY(lat: Double): Float = offsetY + ((maxLat - lat) * scale).toFloat()

        // Outer neon glow path
        val fullPath = Path()
        points.forEachIndexed { idx, p ->
            val x = toX(p.lng)
            val y = toY(p.lat)
            if (idx == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth * 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#3300D4FF")
        }
        canvas.drawPath(fullPath, glowPaint)

        // Speed-colored route segments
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
                speedFrac < 0.35f -> Color.parseColor("#2EE59D")
                speedFrac < 0.70f -> Color.parseColor("#00D4FF")
                speedFrac < 0.90f -> Color.parseColor("#FFB020")
                else -> Color.parseColor("#FF4D5E")
            }
            canvas.drawLine(toX(a.lng), toY(a.lat), toX(b.lng), toY(b.lat), segPaint)
        }

        val start = points.first()
        val end = points.last()
        val sx = toX(start.lng)
        val sy = toY(start.lat)
        val ex = toX(end.lng)
        val ey = toY(end.lat)

        canvas.drawCircle(sx, sy, strokeWidth * 1.1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2EE59D") })
        canvas.drawCircle(sx, sy, strokeWidth * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        canvas.drawCircle(ex, ey, strokeWidth * 1.15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF4D5E") })
        canvas.drawCircle(ex, ey, strokeWidth * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        if (drawLabels) {
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textSize = 15f
                color = Color.WHITE
            }
            canvas.drawText("BAŞ", sx + 14f, sy + 5f, tagPaint)
            canvas.drawText("SON", ex + 14f, ey + 5f, tagPaint)
        }
    }

    fun renderMenuTileBitmap(
        context: Context,
        @DrawableRes iconRes: Int,
        accentHex: String,
        badgeLabel: String? = null
    ): Bitmap {
        val size = 220
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val accent = Color.parseColor(accentHex)

        val rect = RectF(10f, 10f, f - 10f, f - 10f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, f, f,
                ColorUtils.setAlphaComponent(accent, 42),
                Color.parseColor("#0D1520"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, 44f, 44f, bg)
        canvas.drawRoundRect(
            rect, 44f, 44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                color = ColorUtils.setAlphaComponent(accent, 135)
            }
        )

        // Subtle inner glow circle behind icon
        canvas.drawCircle(
            f / 2f, f / 2f, 56f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(accent, 34)
            }
        )

        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(accent)
            val iconHalf = 42
            val c = size / 2
            drawable.setBounds(c - iconHalf, c - iconHalf, c + iconHalf, c + iconHalf)
            drawable.draw(canvas)
        }

        if (!badgeLabel.isNullOrBlank()) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textSize = 20f
                color = Color.parseColor("#081018")
                textAlign = Paint.Align.CENTER
            }
            val bw = max(46f, textPaint.measureText(badgeLabel) + 22f)
            val bRect = RectF(f - bw - 18f, 18f, f - 18f, 52f)
            canvas.drawRoundRect(bRect, 17f, 17f, bp)
            canvas.drawText(badgeLabel, bRect.centerX(), bRect.centerY() + 7f, textPaint)
        }
        return bitmap
    }

    fun renderAssistantCardBitmap(
        context: Context,
        eventType: DrivingEventType?,
        speedInt: Int,
        unitLabel: String,
        slopePercent: Float
    ): Bitmap {
        val size = 500
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val f = size.toFloat()
        val cx = f / 2f
        val cy = f * 0.44f

        val rect = RectF(4f, 4f, f - 4f, f - 4f)
        canvas.drawRoundRect(
            rect, 40f, 40f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, f, f, Color.parseColor("#0B1626"), Color.parseColor("#06090F"), Shader.TileMode.CLAMP)
            }
        )
        canvas.drawRoundRect(
            rect, 40f, 40f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = Color.parseColor("#4400D4FF")
            }
        )

        // Concentric glowing AI orb rings
        val radii = listOf(155f, 118f, 82f)
        val alphas = listOf(22, 40, 72)
        radii.forEachIndexed { idx, r ->
            canvas.drawCircle(
                cx, cy, r,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(Color.parseColor("#00D4FF"), alphas[idx])
                }
            )
        }
        canvas.drawCircle(
            cx, cy, 58f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, 58f,
                    intArrayOf(Color.parseColor("#54E6FF"), Color.parseColor("#0082B8")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Crisp soundwave bars inside the orb
        val barHeights = listOf(16f, 34f, 48f, 30f, 42f, 20f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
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
        val title = eventType?.titleTr ?: "Yol Asistanı"
        canvas.drawText(
            title,
            cx,
            f - 102f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(disp, Typeface.BOLD)
                textSize = 30f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#F2F6FC")
            }
        )
        canvas.drawText(
            "$speedInt $unitLabel  ·  Eğim ${String.format(java.util.Locale.US, "%%%+.1f", slopePercent)}",
            cx,
            f - 54f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(mono, Typeface.BOLD)
                textSize = 20f
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#00D4FF")
            }
        )
        return bitmap
    }
}
