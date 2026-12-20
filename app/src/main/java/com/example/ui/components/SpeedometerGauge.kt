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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SpeedUnit
import com.example.ui.theme.LocalCockpitAccents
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
    isHudCompact: Boolean = false
) {
    val accents = LocalCockpitAccents.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val maxScale = if (speedUnit == SpeedUnit.KMH) 220f else 140f
    val isOverLimit = speedValue > speedLimit
    val isNearLimit = speedValue >= (speedLimit - 10) && !isOverLimit && speedValue > 0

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
            else -> primaryColor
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
            val strokePx = size.minDimension * 0.068f
            val inset = strokePx * 1.15f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val startAngle = 135f
            val sweepTotal = 270f
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcSize.width / 2f

            // Subtle ambient radial glow inside dial
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (isOverLimit) 0.22f else 0.11f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.05f
                ),
                radius = radius * 1.05f,
                center = center
            )

            // Background track arc
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Tick marks around the dial
            val totalTicks = 22
            for (i in 0..totalTicks) {
                val frac = i.toFloat() / totalTicks
                val angleDeg = startAngle + frac * sweepTotal
                val rad = angleDeg * (PI / 180.0)
                val isMajor = i % 2 == 0
                val innerR = radius - strokePx * if (isMajor) 1.05f else 0.78f
                val outerR = radius - strokePx * 0.56f
                val p1 = Offset(
                    center.x + (innerR * cos(rad)).toFloat(),
                    center.y + (innerR * sin(rad)).toFloat()
                )
                val p2 = Offset(
                    center.x + (outerR * cos(rad)).toFloat(),
                    center.y + (outerR * sin(rad)).toFloat()
                )
                drawLine(
                    color = if (frac <= animatedFraction && animatedFraction > 0.01f) {
                        activeColor.copy(alpha = 0.9f)
                    } else {
                        mutedTickColor
                    },
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 4f else 2f,
                    cap = StrokeCap.Round
                )
            }

            // Active speed sweep arc
            if (animatedFraction > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to primaryColor,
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

            // Speed limit marker notch
            val limitAngleRad = (startAngle + limitFraction * sweepTotal) * (PI / 180.0)
            val markerInner = radius - strokePx * 0.72f
            val markerOuter = radius + strokePx * 0.72f
            drawLine(
                color = accents.warningAmber,
                start = Offset(
                    center.x + (markerInner * cos(limitAngleRad)).toFloat(),
                    center.y + (markerInner * sin(limitAngleRad)).toFloat()
                ),
                end = Offset(
                    center.x + (markerOuter * cos(limitAngleRad)).toFloat(),
                    center.y + (markerOuter * sin(limitAngleRad)).toFloat()
                ),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )

            // Active endpoint glowing dot
            val dotAngleRad = (startAngle + animatedFraction * sweepTotal) * (PI / 180.0)
            val dotCenter = Offset(
                center.x + (radius * cos(dotAngleRad)).toFloat(),
                center.y + (radius * sin(dotAngleRad)).toFloat()
            )
            drawCircle(
                color = activeColor.copy(alpha = 0.35f),
                radius = strokePx * 0.7f,
                center = dotCenter
            )
            drawCircle(
                color = Color.White,
                radius = strokePx * 0.28f,
                center = dotCenter
            )
        }

        // Center digital readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Speed limit mini pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(
                        color = if (isOverLimit) accents.alertContainer else accents.warningContainer,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = (if (isOverLimit) accents.alertRed else accents.warningAmber).copy(alpha = 0.6f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "LİMİT $speedLimit",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isOverLimit) accents.alertRed else accents.warningAmber,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = speedValue.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = if (isHudCompact) 84.sp else 72.sp,
                    lineHeight = if (isHudCompact) 86.sp else 74.sp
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

            // Compass chip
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
                    tint = MaterialTheme.colorScheme.primary,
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
