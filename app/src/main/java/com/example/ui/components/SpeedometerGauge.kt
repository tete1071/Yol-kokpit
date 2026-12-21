package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.GaugeStyle
import com.example.data.SpeedUnit
import com.example.ui.theme.LocalCockpitAccents
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SpeedometerGauge(
    speedValue: Int,
    speedUnit: SpeedUnit,
    speedLimit: Int,
    headingCardinal: String,
    headingDegrees: String,
    modifier: Modifier = Modifier,
    gaugeStyle: GaugeStyle = GaugeStyle.SPORT,
    distanceMeters: Double = 0.0,
    accelerationMps2: Float = 0f,
    isHudCompact: Boolean = false
) {
    val accents = LocalCockpitAccents.current
    val maxScale = if (speedUnit == SpeedUnit.KMH) 220f else 140f
    val isOverLimit = speedValue > speedLimit
    val isNearLimit = speedValue >= (speedLimit - 10) && !isOverLimit && speedValue > 0

    val baseAccent = when (gaugeStyle) {
        GaugeStyle.SPORT -> MaterialTheme.colorScheme.primary
        GaugeStyle.GT_DUAL -> accents.alertRed
        GaugeStyle.TRACK -> accents.warningAmber
        GaugeStyle.HUD -> accents.connectedGreen
        GaugeStyle.RETRO -> Color(0xFFFF2E88)
        GaugeStyle.CLASSIC -> accents.warningAmber
        GaugeStyle.MINIMAL -> Color(0xFF4EA8FF)
    }

    val targetFraction = (speedValue.toFloat() / maxScale).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "speed_arc_fraction"
    )

    val activeColor by animateColorAsState(
        targetValue = when {
            isOverLimit -> accents.alertRed
            isNearLimit -> accents.warningAmber
            else -> baseAccent
        },
        animationSpec = tween(250),
        label = "speed_active_color"
    )

    val limitFraction = (speedLimit.toFloat() / maxScale).coerceIn(0f, 1f)
    val trackColor = accents.gaugeTrack
    val mutedTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .widthIn(max = if (isHudCompact) 380.dp else 310.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (gaugeStyle) {
                GaugeStyle.SPORT, GaugeStyle.GT_DUAL -> drawSportGauge(
                    animatedFraction = animatedFraction,
                    limitFraction = limitFraction,
                    activeColor = activeColor,
                    baseAccent = baseAccent,
                    trackColor = trackColor,
                    mutedTickColor = mutedTickColor,
                    warningAmber = accents.warningAmber,
                    isOverLimit = isOverLimit
                )
                GaugeStyle.HUD, GaugeStyle.TRACK -> drawHudGauge(
                    animatedFraction = animatedFraction,
                    limitFraction = limitFraction,
                    activeColor = activeColor,
                    baseAccent = baseAccent,
                    warningAmber = accents.warningAmber,
                    alertRed = accents.alertRed,
                    accelMps2 = accelerationMps2
                )
                GaugeStyle.RETRO -> drawMinimalGauge(
                    animatedFraction = animatedFraction,
                    limitFraction = limitFraction,
                    activeColor = activeColor,
                    trackColor = trackColor,
                    warningAmber = accents.warningAmber,
                    isOverLimit = isOverLimit
                )
                GaugeStyle.CLASSIC -> drawClassicGauge(
                    animatedFraction = animatedFraction,
                    limitFraction = limitFraction,
                    activeColor = activeColor,
                    baseAccent = baseAccent,
                    alertRed = accents.alertRed
                )
                GaugeStyle.MINIMAL -> drawMinimalGauge(
                    animatedFraction = animatedFraction,
                    limitFraction = limitFraction,
                    activeColor = activeColor,
                    trackColor = trackColor,
                    warningAmber = accents.warningAmber,
                    isOverLimit = isOverLimit
                )
            }
        }

        // Center digital readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(
                        color = if (isOverLimit) accents.alertContainer else baseAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = (if (isOverLimit) accents.alertRed else baseAccent).copy(alpha = 0.55f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (gaugeStyle == GaugeStyle.CLASSIC) "LİMİT $speedLimit" else "${gaugeStyle.displayName.uppercase()} · LİM $speedLimit",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isOverLimit) accents.alertRed else baseAccent,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = speedValue.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = when {
                        isHudCompact -> 84.sp
                        gaugeStyle == GaugeStyle.MINIMAL -> 82.sp
                        else -> 72.sp
                    },
                    lineHeight = if (isHudCompact) 86.sp else 76.sp
                ),
                color = if (isOverLimit) accents.alertRed else MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = speedUnit.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (gaugeStyle == GaugeStyle.CLASSIC) {
                val distVal = distanceMeters * speedUnit.distanceFactorFromMeters
                Box(
                    modifier = Modifier
                        .background(Color(0xFF140D05), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF8A6838), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%05.1f %s", distVal, speedUnit.distanceLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFFD06E),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Explore,
                        contentDescription = "Pusula yönü",
                        tint = baseAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "$headingCardinal  $headingDegrees",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSportGauge(
    animatedFraction: Float,
    limitFraction: Float,
    activeColor: Color,
    baseAccent: Color,
    trackColor: Color,
    mutedTickColor: Color,
    warningAmber: Color,
    isOverLimit: Boolean
) {
    val strokePx = size.minDimension * 0.068f
    val inset = strokePx * 1.15f
    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
    val topLeft = Offset(inset, inset)
    val startAngle = 135f
    val sweepTotal = 270f
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = arcSize.width / 2f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                activeColor.copy(alpha = if (isOverLimit) 0.24f else 0.12f),
                Color.Transparent
            ),
            center = center,
            radius = radius * 1.05f
        ),
        radius = radius * 1.05f,
        center = center
    )

    drawArc(
        color = trackColor,
        startAngle = startAngle,
        sweepAngle = sweepTotal,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round)
    )

    val totalTicks = 22
    for (i in 0..totalTicks) {
        val frac = i.toFloat() / totalTicks
        val rad = (startAngle + frac * sweepTotal) * (PI / 180.0)
        val isMajor = i % 2 == 0
        val innerR = radius - strokePx * if (isMajor) 1.05f else 0.78f
        val outerR = radius - strokePx * 0.56f
        drawLine(
            color = if (frac <= animatedFraction && animatedFraction > 0.01f) {
                activeColor.copy(alpha = 0.9f)
            } else mutedTickColor,
            start = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat()),
            end = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat()),
            strokeWidth = if (isMajor) 4f else 2f,
            cap = StrokeCap.Round
        )
    }

    if (animatedFraction > 0.005f) {
        drawArc(
            brush = Brush.sweepGradient(
                0.0f to baseAccent,
                0.55f to activeColor,
                1.0f to activeColor,
                center = center
            ),
            startAngle = startAngle,
            sweepAngle = sweepTotal * animatedFraction,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }

    val limitAngleRad = (startAngle + limitFraction * sweepTotal) * (PI / 180.0)
    drawLine(
        color = warningAmber,
        start = Offset(
            center.x + ((radius - strokePx * 0.72f) * cos(limitAngleRad)).toFloat(),
            center.y + ((radius - strokePx * 0.72f) * sin(limitAngleRad)).toFloat()
        ),
        end = Offset(
            center.x + ((radius + strokePx * 0.72f) * cos(limitAngleRad)).toFloat(),
            center.y + ((radius + strokePx * 0.72f) * sin(limitAngleRad)).toFloat()
        ),
        strokeWidth = 6f,
        cap = StrokeCap.Round
    )

    val dotAngleRad = (startAngle + animatedFraction * sweepTotal) * (PI / 180.0)
    val dotCenter = Offset(
        center.x + (radius * cos(dotAngleRad)).toFloat(),
        center.y + (radius * sin(dotAngleRad)).toFloat()
    )
    drawCircle(color = activeColor.copy(alpha = 0.35f), radius = strokePx * 0.7f, center = dotCenter)
    drawCircle(color = Color.White, radius = strokePx * 0.28f, center = dotCenter)
}

private fun DrawScope.drawHudGauge(
    animatedFraction: Float,
    limitFraction: Float,
    activeColor: Color,
    baseAccent: Color,
    warningAmber: Color,
    alertRed: Color,
    accelMps2: Float
) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = size.minDimension * 0.41f
    val gridColor = baseAccent.copy(alpha = 0.14f)

    drawLine(gridColor, Offset(center.x - radius - 14f, center.y), Offset(center.x + radius + 14f, center.y), strokeWidth = 1.5f)
    drawLine(gridColor, Offset(center.x, center.y - radius - 14f), Offset(center.x, center.y + radius + 14f), strokeWidth = 1.5f)
    drawCircle(
        color = gridColor,
        radius = radius - 34f,
        center = center,
        style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
    )

    val startAngle = 140f
    val sweepTotal = 260f
    val segments = 32
    for (i in 0 until segments) {
        val f = i.toFloat() / (segments - 1)
        val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
        val isLit = f <= animatedFraction && animatedFraction > 0.01f
        val innerR = radius - if (i % 4 == 0) 24f else 16f
        val outerR = radius + if (i % 4 == 0) 14f else 10f
        val segColor = when {
            !isLit -> baseAccent.copy(alpha = 0.16f)
            f >= limitFraction -> alertRed
            f >= limitFraction * 0.85f -> warningAmber
            else -> activeColor
        }
        drawLine(
            color = segColor,
            start = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat()),
            end = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat()),
            strokeWidth = 9f,
            cap = StrokeCap.Butt
        )
    }

    // Mini acceleration bar at bottom
    val barW = size.width * 0.44f
    val barH = 10f
    val barTop = center.y + radius * 0.72f
    drawRoundRect(
        color = baseAccent.copy(alpha = 0.18f),
        topLeft = Offset(center.x - barW / 2f, barTop),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(5f, 5f)
    )
    val norm = (accelMps2 / 4.5f).coerceIn(-1f, 1f)
    val fillW = (barW / 2f) * kotlin.math.abs(norm)
    val left = if (norm >= 0f) center.x else center.x - fillW
    drawRoundRect(
        color = if (norm >= 0f) activeColor else alertRed,
        topLeft = Offset(left, barTop),
        size = Size(fillW, barH),
        cornerRadius = CornerRadius(5f, 5f)
    )
}

private fun DrawScope.drawClassicGauge(
    animatedFraction: Float,
    limitFraction: Float,
    activeColor: Color,
    baseAccent: Color,
    alertRed: Color
) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = size.minDimension * 0.42f
    val startAngle = 135f
    val sweepTotal = 270f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF2B1D0D), Color(0xFF100A04)),
            center = center,
            radius = radius + 18f
        ),
        radius = radius + 18f,
        center = center
    )
    drawCircle(
        color = Color(0xFF8C6630),
        radius = radius + 18f,
        center = center,
        style = Stroke(width = 8f)
    )
    drawCircle(
        color = baseAccent.copy(alpha = 0.45f),
        radius = radius + 6f,
        center = center,
        style = Stroke(width = 2f)
    )

    for (i in 0..22) {
        val f = i / 22f
        val rad = (startAngle + f * sweepTotal) * (PI / 180.0)
        val isMajor = i % 2 == 0
        val innerR = radius - if (isMajor) 26f else 16f
        val outerR = radius + 2f
        drawLine(
            color = when {
                f >= limitFraction -> alertRed
                isMajor -> baseAccent
                else -> Color(0xFF8A6838)
            },
            start = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat()),
            end = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat()),
            strokeWidth = if (isMajor) 5f else 2.5f,
            cap = StrokeCap.Round
        )
    }

    val needleRad = (startAngle + animatedFraction * sweepTotal) * (PI / 180.0)
    drawLine(
        color = if (activeColor == alertRed) alertRed else Color(0xFFFF6F2C),
        start = Offset(center.x + ((radius - 58f) * cos(needleRad)).toFloat(), center.y + ((radius - 58f) * sin(needleRad)).toFloat()),
        end = Offset(center.x + ((radius + 4f) * cos(needleRad)).toFloat(), center.y + ((radius + 4f) * sin(needleRad)).toFloat()),
        strokeWidth = 9f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawMinimalGauge(
    animatedFraction: Float,
    limitFraction: Float,
    activeColor: Color,
    trackColor: Color,
    warningAmber: Color,
    isOverLimit: Boolean
) {
    val strokePx = size.minDimension * 0.032f
    val inset = strokePx * 2.2f
    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
    val topLeft = Offset(inset, inset)
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = arcSize.width / 2f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(activeColor.copy(alpha = if (isOverLimit) 0.2f else 0.1f), Color.Transparent),
            center = center,
            radius = radius * 1.02f
        ),
        radius = radius * 1.02f,
        center = center
    )

    drawArc(
        color = trackColor.copy(alpha = 0.7f),
        startAngle = 130f,
        sweepAngle = 280f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round)
    )
    if (animatedFraction > 0.005f) {
        drawArc(
            color = activeColor,
            startAngle = 130f,
            sweepAngle = 280f * animatedFraction,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
    val limRad = (130f + limitFraction * 280f) * (PI / 180.0)
    drawCircle(
        color = warningAmber,
        radius = strokePx * 0.65f,
        center = Offset(center.x + (radius * cos(limRad)).toFloat(), center.y + (radius * sin(limRad)).toFloat())
    )
}
