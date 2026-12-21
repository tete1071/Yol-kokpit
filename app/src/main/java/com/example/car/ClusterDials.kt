package com.example.car

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.example.data.DriveTelemetry
import com.example.data.SpeedUnit
import com.example.data.ZeroToHundredState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Additional centerpiece dial renderers for Android Auto widescreen cluster:
 * GT_DUAL (speed + live G-Force ball + slope %), TRACK (rally shift lights + 0–100 stopwatch),
 * and RETRO (80s synthwave neon horizon & classic analog needle).
 */
object ClusterDials {

    fun drawGtDualDial(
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
        isOverLimit: Boolean,
        telemetry: DriveTelemetry
    ) {
        val red = Color.parseColor("#FF2B3D")
        val dialAccent = if (isOverLimit) red else accent

        // Main speed dial shifted subtly left so G-Force & Slope sub-pods hug it symmetrically
        val mainCx = cx
        val mainCy = cy
        val startAngle = 140f
        val sweep = 260f
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)

        // Outer ambient halo
        canvas.drawCircle(
            mainCx, mainCy, r * 1.12f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    mainCx, mainCy, r * 1.12f,
                    intArrayOf(ColorUtils.setAlphaComponent(dialAccent, 48), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
            }
        )

        // Dial backing
        canvas.drawCircle(
            mainCx, mainCy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    mainCx, mainCy, r,
                    intArrayOf(Color.parseColor("#141B26"), Color.parseColor("#080B10")),
                    null, Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawCircle(
            mainCx, mainCy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.03f).coerceIn(3f, 6f)
                color = ColorUtils.setAlphaComponent(dialAccent, 180)
            }
        )

        // Speed progress arc
        val arcRect = RectF(mainCx - r * 0.88f, mainCy - r * 0.88f, mainCx + r * 0.88f, mainCy + r * 0.88f)
        canvas.drawArc(
            arcRect, startAngle, sweep, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (r * 0.06f).coerceIn(6f, 14f)
                strokeCap = Paint.Cap.ROUND
                color = Color.parseColor("#1B2533")
            }
        )
        if (frac > 0.005f) {
            canvas.drawArc(
                arcRect, startAngle, sweep * frac, false,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (r * 0.06f).coerceIn(6f, 14f)
                    strokeCap = Paint.Cap.ROUND
                    color = dialAccent
                }
            )
        }

        // Redline & limit marker
        val limRad = (startAngle + limFrac * sweep) * (PI / 180.0)
        canvas.drawCircle(
            mainCx + (r * 0.88f * cos(limRad)).toFloat(),
            mainCy + (r * 0.88f * sin(limRad)).toFloat(),
            (r * 0.036f).coerceIn(4f, 9f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
        )

        // Precision ticks
        for (i in 0..24) {
            val f = i / 24f
            val rad = (startAngle + f * sweep) * (PI / 180.0)
            val isMajor = i % 4 == 0
            val rIn = r * if (isMajor) 0.72f else 0.77f
            val rOut = r * 0.81f
            canvas.drawLine(
                mainCx + (rIn * cos(rad)).toFloat(), mainCy + (rIn * sin(rad)).toFloat(),
                mainCx + (rOut * cos(rad)).toFloat(), mainCy + (rOut * sin(rad)).toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = if (isMajor) 3f else 1.5f
                    color = if (f <= frac) dialAccent else Color.parseColor("#334155")
                }
            )
        }

        // Central digital speed
        canvas.drawText(
            speed.toInt().toString(),
            mainCx, mainCy - r * 0.04f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.56f).coerceIn(36f, 112f)
                textAlign = Paint.Align.CENTER
                color = if (isOverLimit) Color.parseColor("#FF5C6C") else Color.WHITE
            }
        )
        canvas.drawText(
            unit.label.uppercase(),
            mainCx, mainCy + r * 0.14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.11f).coerceIn(11f, 22f)
                letterSpacing = 0.14f
                textAlign = Paint.Align.CENTER
                color = dialAccent
            }
        )

        // Embedded G-Force radar bullseye inside lower dial half
        val gCy = mainCy + r * 0.44f
        val gR = r * 0.25f
        canvas.drawCircle(
            mainCx, gCy, gR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B1018") }
        )
        canvas.drawCircle(
            mainCx, gCy, gR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#2A394C")
            }
        )
        canvas.drawCircle(
            mainCx, gCy, gR * 0.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 1.2f
                color = Color.parseColor("#1E2C3C")
                pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
            }
        )
        canvas.drawLine(mainCx - gR, gCy, mainCx + gR, gCy, Paint().apply { color = Color.parseColor("#1E2C3C"); strokeWidth = 1f })
        canvas.drawLine(mainCx, gCy - gR, mainCx, gCy + gR, Paint().apply { color = Color.parseColor("#1E2C3C"); strokeWidth = 1f })

        val latNorm = (telemetry.lateralG / 1.0f).coerceIn(-0.9f, 0.9f)
        val lonNorm = (telemetry.longitudinalG / 1.0f).coerceIn(-0.9f, 0.9f)
        val bx = mainCx + latNorm * gR
        val by = gCy - lonNorm * gR
        canvas.drawCircle(
            bx, by, (gR * 0.22f).coerceIn(4f, 9f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dialAccent }
        )
        canvas.drawCircle(
            bx, by, (gR * 0.11f).coerceIn(2f, 5f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )

        // Small G & slope labels flanking the bullseye inside dial
        val gVal = kotlin.math.sqrt(telemetry.lateralG * telemetry.lateralG + telemetry.longitudinalG * telemetry.longitudinalG)
        canvas.drawText(
            String.format(Locale.US, "%.2fG", gVal),
            mainCx - gR - r * 0.16f, gCy + 5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.095f).coerceIn(10f, 18f)
                textAlign = Paint.Align.CENTER
                color = Color.parseColor("#CBD5E1")
            }
        )
        canvas.drawText(
            String.format(Locale.US, "%+.0f%%", telemetry.slopePercent),
            mainCx + gR + r * 0.16f, gCy + 5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.095f).coerceIn(10f, 18f)
                textAlign = Paint.Align.CENTER
                color = if (kotlin.math.abs(telemetry.slopePercent) >= 4f) Color.parseColor("#FFB020") else Color.parseColor("#2EE59D")
            }
        )
    }

    fun drawTrackRallyDial(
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
        isOverLimit: Boolean,
        telemetry: DriveTelemetry,
        bestZeroToHundredMs: Long
    ) {
        val red = Color.parseColor("#FF2B3D")
        val green = Color.parseColor("#2EE59D")
        val amber = Color.parseColor("#FFD026")
        val active = if (isOverLimit) red else accent
        val frac = (speed / maxScale).coerceIn(0f, 1f)

        // Octagonal / squared-circle motorsport housing
        val boxW = r * 2.02f
        val boxH = r * 1.82f
        val housing = RectF(cx - boxW / 2f, cy - boxH / 2f, cx + boxW / 2f, cy + boxH / 2f)
        val corner = r * 0.24f
        canvas.drawRoundRect(
            housing, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    housing.left, housing.top, housing.left, housing.bottom,
                    Color.parseColor("#111722"), Color.parseColor("#080B10"), Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRoundRect(
            housing, corner, corner,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3f
                color = ColorUtils.setAlphaComponent(active, 190)
            }
        )

        // Top F1-style shift lights row
        val lightCount = 12
        val rowW = boxW * 0.78f
        val lGap = rowW * 0.025f
        val lR = (rowW / lightCount - lGap) * 0.42f
        val lightY = housing.top + boxH * 0.14f
        for (i in 0 until lightCount) {
            val lf = (i + 1).toFloat() / lightCount
            val lx = cx - rowW / 2f + (rowW / lightCount) * (i + 0.5f)
            val lit = frac >= lf - 0.04f && speed > 1f
            val lColor = when {
                !lit -> Color.parseColor("#1B2330")
                i >= 9 -> red
                i >= 6 -> amber
                else -> green
            }
            canvas.drawCircle(lx, lightY, lR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lColor })
        }

        // Giant racing speed readout
        canvas.drawText(
            speed.toInt().toString(),
            cx, cy + r * 0.12f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.76f).coerceIn(48f, 138f)
                textAlign = Paint.Align.CENTER
                color = if (isOverLimit) Color.parseColor("#FF5C6C") else Color.WHITE
            }
        )
        canvas.drawText(
            "${unit.label.uppercase()} · PİST MODU",
            cx, cy + r * 0.30f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.10f).coerceIn(10f, 18f)
                letterSpacing = 0.14f
                textAlign = Paint.Align.CENTER
                color = active
            }
        )

        // Bottom 0–100 km/s live stopwatch card
        val swRect = RectF(cx - boxW * 0.42f, cy + r * 0.40f, cx + boxW * 0.42f, housing.bottom - boxH * 0.09f)
        val swColor = when (telemetry.zeroToHundredState) {
            ZeroToHundredState.TIMING -> amber
            ZeroToHundredState.DONE -> green
            ZeroToHundredState.READY -> Color.parseColor("#4EA8FF")
        }
        canvas.drawRoundRect(
            swRect, 14f, 14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0F16") }
        )
        canvas.drawRoundRect(
            swRect, 14f, 14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f
                color = ColorUtils.setAlphaComponent(swColor, 165)
            }
        )
        val zLabel = when (telemetry.zeroToHundredState) {
            ZeroToHundredState.TIMING -> "0–100 ÖLÇÜLÜYOR"
            ZeroToHundredState.DONE -> "0–100 TAMAM"
            ZeroToHundredState.READY -> "0–100 HAZIR"
        }
        canvas.drawText(
            zLabel,
            swRect.left + swRect.width() * 0.07f, swRect.top + swRect.height() * 0.38f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (swRect.height() * 0.24f).coerceIn(9f, 16f)
                letterSpacing = 0.06f
                color = swColor
            }
        )
        val bestStr = if (bestZeroToHundredMs > 0L) {
            String.format(Locale("tr", "TR"), "Rekor %.2f sn", bestZeroToHundredMs / 1000f)
        } else "Rekor —"
        canvas.drawText(
            bestStr,
            swRect.left + swRect.width() * 0.07f, swRect.top + swRect.height() * 0.78f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.NORMAL)
                textSize = (swRect.height() * 0.23f).coerceIn(9f, 15f)
                color = Color.parseColor("#94A3B8")
            }
        )
        canvas.drawText(
            telemetry.formattedZeroToHundred(),
            swRect.right - swRect.width() * 0.07f, swRect.centerY() + swRect.height() * 0.14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (swRect.height() * 0.42f).coerceIn(14f, 28f)
                textAlign = Paint.Align.RIGHT
                color = Color.WHITE
            }
        )
    }

    fun drawRetroSynthDial(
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
        val pink = Color.parseColor("#FF2E88")
        val cyan = Color.parseColor("#00F0FF")
        val sunTop = Color.parseColor("#FFE600")
        val sunBot = Color.parseColor("#FF2E88")

        // Clip inside circular retro visor
        val save = canvas.save()
        val clip = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        canvas.clipPath(clip)

        // Synthwave sky gradient
        canvas.drawRect(
            cx - r, cy - r, cx + r, cy + r,
            Paint().apply {
                shader = LinearGradient(
                    cx, cy - r, cx, cy + r,
                    intArrayOf(Color.parseColor("#12052E"), Color.parseColor("#2A0A4A"), Color.parseColor("#090418")),
                    floatArrayOf(0f, 0.54f, 1f), Shader.TileMode.CLAMP
                )
            }
        )

        // Retro striped sun on horizon
        val horizonY = cy + r * 0.10f
        val sunR = r * 0.44f
        canvas.drawCircle(
            cx, horizonY - sunR * 0.15f, sunR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    cx, horizonY - sunR, cx, horizonY + sunR * 0.5f,
                    sunTop, sunBot, Shader.TileMode.CLAMP
                )
            }
        )
        val bandPaint = Paint().apply { color = Color.parseColor("#22073D") }
        for (b in 0..4) {
            val by = horizonY - sunR * 0.18f + b * (r * 0.068f)
            canvas.drawRect(cx - sunR, by, cx + sunR, by + (r * 0.015f + b * 1.4f), bandPaint)
        }

        // Perspective neon ground grid
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(pink, 145); strokeWidth = 1.6f
        }
        canvas.drawLine(cx - r, horizonY, cx + r, horizonY, Paint().apply { color = cyan; strokeWidth = 2.5f })
        for (g in -5..5) {
            canvas.drawLine(cx + g * r * 0.11f, horizonY, cx + g * r * 0.46f, cy + r, gridPaint)
        }
        for (h in 1..4) {
            val hy = horizonY + (h * h) / 16f * (r * 0.88f)
            canvas.drawLine(cx - r, hy, cx + r, hy, gridPaint)
        }
        canvas.restoreToCount(save)

        // Dual neon outer rims
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = (r * 0.036f).coerceIn(4f, 8f)
            color = if (isOverLimit) Color.parseColor("#FF3B4E") else cyan
        })
        canvas.drawCircle(cx, cy, r * 0.92f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2f
            color = ColorUtils.setAlphaComponent(pink, 200)
        })

        // Glowing needle
        val startAngle = 140f
        val sweep = 260f
        val frac = (speed / maxScale).coerceIn(0f, 1f)
        val limFrac = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
        val arcRect = RectF(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f)
        canvas.drawArc(arcRect, startAngle, sweep * frac, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = (r * 0.042f).coerceIn(4f, 9f); strokeCap = Paint.Cap.ROUND
            color = if (isOverLimit) Color.parseColor("#FF3B4E") else accent
        })
        val limRad = (startAngle + limFrac * sweep) * (PI / 180.0)
        canvas.drawCircle(
            cx + (r * 0.85f * cos(limRad)).toFloat(), cy + (r * 0.85f * sin(limRad)).toFloat(),
            (r * 0.035f).coerceIn(4f, 8f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sunTop }
        )

        val nRad = (startAngle + frac * sweep) * (PI / 180.0)
        canvas.drawLine(
            cx, cy,
            cx + (r * 0.78f * cos(nRad)).toFloat(), cy + (r * 0.78f * sin(nRad)).toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = (r * 0.032f).coerceIn(3f, 7f); strokeCap = Paint.Cap.ROUND
                color = Color.WHITE
            }
        )
        canvas.drawCircle(cx, cy, r * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pink })

        // High-contrast speed text centered slightly low for synth vibe
        canvas.drawText(
            speed.toInt().toString(),
            cx, cy + r * 0.48f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(monFont, Typeface.BOLD)
                textSize = (r * 0.42f).coerceIn(28f, 82f)
                textAlign = Paint.Align.CENTER
                color = if (isOverLimit) Color.parseColor("#FF5C6C") else cyan
            }
        )
        canvas.drawText(
            unit.label.uppercase(),
            cx, cy + r * 0.66f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(dispFont, Typeface.BOLD)
                textSize = (r * 0.11f).coerceIn(10f, 20f)
                letterSpacing = 0.16f
                textAlign = Paint.Align.CENTER
                color = sunTop
            }
        )
    }
}
