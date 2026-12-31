package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.ui.platform.LocalContext
import com.example.data.GaugeStyle
import com.example.ui.components.RoutePathCanvas
import com.example.R
import com.example.data.CarConnectionStatus
import com.example.data.GpsStatus
import com.example.data.NavigationHelper
import com.example.data.TripState
import com.example.ui.MainUiState
import com.example.ui.components.SpeedometerGauge
import com.example.ui.theme.LocalCockpitAccents

@Composable
fun CockpitScreen(
    uiState: MainUiState,
    onRequestLocationPermission: () -> Unit,
    onToggleTrip: () -> Unit,
    onFinishAndSaveTrip: ((Long?) -> Unit) -> Unit,
    onResetTrip: () -> Unit,
    onGaugeStyleChange: (GaugeStyle) -> Unit,
    onToggleHud: () -> Unit,
    onExitHud: () -> Unit,
    onOpenCarHub: () -> Unit,
    onOpenTripsHistory: () -> Unit,
    onSpeakText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accents = LocalCockpitAccents.current
    val telemetry = uiState.telemetry
    val settings = uiState.settings
    val unit = settings.speedUnit

    val currentSpeedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
    val isOverLimit = currentSpeedInt > settings.speedLimitValue

    if (uiState.hudModeEnabled) {
        BackHandler { onExitHud() }
        HudFocusOverlay(
            speedInt = currentSpeedInt,
            uiState = uiState,
            isOverLimit = isOverLimit,
            onExitHud = onExitHud,
            onToggleTrip = onToggleTrip,
            modifier = modifier
        )
        return
    }

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Brand & Connection Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.app_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleHud,
                    modifier = Modifier
                        .testTag("hud_toggle_button")
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = stringResource(R.string.hud_enter),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Status Badges Row (Android Auto + GPS)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val (carLabel, carColor, carContainer) = when (telemetry.carConnectionStatus) {
                    CarConnectionStatus.ANDROID_AUTO_PROJECTION -> Triple(
                        stringResource(R.string.status_auto_connected),
                        accents.connectedGreen,
                        accents.connectedContainer
                    )
                    CarConnectionStatus.AUTOMOTIVE_OS -> Triple(
                        stringResource(R.string.status_auto_native),
                        accents.connectedGreen,
                        accents.connectedContainer
                    )
                    CarConnectionStatus.NOT_CONNECTED -> Triple(
                        stringResource(R.string.status_auto_disconnected),
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                StatusPill(
                    icon = Icons.Rounded.DirectionsCar,
                    text = carLabel,
                    accentColor = carColor,
                    containerColor = carContainer,
                    onClick = onOpenCarHub,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("car_status_pill")
                )

                val (gpsLabel, gpsIcon, gpsColor, gpsContainer) = when (telemetry.gpsStatus) {
                    GpsStatus.ACTIVE -> GpsBadgeStyle(
                        stringResource(R.string.gps_active),
                        Icons.Rounded.GpsFixed,
                        accents.connectedGreen,
                        accents.connectedContainer
                    )
                    GpsStatus.SEARCHING -> GpsBadgeStyle(
                        stringResource(R.string.gps_searching),
                        Icons.Rounded.GpsNotFixed,
                        accents.warningAmber,
                        accents.warningContainer
                    )
                    GpsStatus.DISABLED -> GpsBadgeStyle(
                        stringResource(R.string.gps_disabled),
                        Icons.Rounded.GpsOff,
                        accents.alertRed,
                        accents.alertContainer
                    )
                    GpsStatus.NO_PERMISSION -> GpsBadgeStyle(
                        stringResource(R.string.gps_no_permission),
                        Icons.Rounded.GpsOff,
                        accents.warningAmber,
                        accents.warningContainer
                    )
                }
                StatusPill(
                    icon = gpsIcon,
                    text = gpsLabel,
                    accentColor = gpsColor,
                    containerColor = gpsContainer,
                    onClick = {
                        if (telemetry.gpsStatus == GpsStatus.NO_PERMISSION) {
                            onRequestLocationPermission()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gps_status_pill")
                )
            }

            // Compact read-only Voice Announcement Banner (greeting, farewell, road, car & weather)
            val bannerText = when {
                uiState.assistant.latestMessage != null -> uiState.assistant.latestMessage.text
                settings.driverName.isNotBlank() && settings.welcomeMessage.isNotBlank() ->
                    "${settings.driverName} — ${settings.welcomeMessage}"
                settings.welcomeMessage.isNotBlank() -> settings.welcomeMessage
                settings.driverName.isNotBlank() -> "${settings.driverName} — Yol, araç ve hava durumu bildirimleri hazır."
                else -> "Hoş geldiniz. Yol, araç ve hava durumu bildirimleri hazır."
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .testTag("cockpit_announcement_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.assistant.activeEvent?.titleTr
                                ?: uiState.assistant.latestMessage?.eventType?.titleTr
                                ?: "Sesli Bildirim",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                    }
                    IconButton(
                        onClick = { onSpeakText(bannerText) },
                        modifier = Modifier.testTag("cockpit_assistant_speak_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.assistant_voice_speak),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Over-speed alert banner
            AnimatedVisibility(
                visible = isOverLimit,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accents.alertContainer)
                        .border(1.dp, accents.alertRed.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = stringResource(R.string.speed_limit_warning),
                        tint = accents.alertRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.speed_limit_warning)} (${settings.speedLimitValue} ${unit.label})",
                        style = MaterialTheme.typography.labelLarge,
                        color = accents.alertRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Hero Speedometer Gauge
            SpeedometerGauge(
                speedValue = currentSpeedInt,
                speedUnit = unit,
                speedLimit = settings.speedLimitValue,
                headingCardinal = telemetry.formattedHeadingCardinal(),
                headingDegrees = telemetry.formattedHeadingDegrees(),
                gaugeStyle = settings.gaugeStyle,
                distanceMeters = telemetry.distanceMeters,
                accelerationMps2 = telemetry.accelerationMps2
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Switchable Gauge Style Selector Pills (synced with Android Auto)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GaugeStyle.entries.forEach { style ->
                    val selected = settings.gaugeStyle == style
                    val chipAccent = when (style) {
                        GaugeStyle.SPORT -> MaterialTheme.colorScheme.primary
                        GaugeStyle.GT_DUAL -> accents.alertRed
                        GaugeStyle.TRACK -> accents.warningAmber
                        GaugeStyle.HUD -> accents.connectedGreen
                        GaugeStyle.RETRO -> Color(0xFFFF2E88)
                        GaugeStyle.CLASSIC -> accents.warningAmber
                        GaugeStyle.MINIMAL -> Color(0xFF4EA8FF)
                    }
                    Surface(
                        onClick = { onGaugeStyleChange(style) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) chipAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) chipAccent else accents.cardBorder
                        ),
                        modifier = Modifier.testTag("gauge_style_${style.name.lowercase()}")
                    ) {
                        Text(
                            text = style.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) chipAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Permission Callout (only shown if location permission not granted)
            AnimatedVisibility(visible = telemetry.gpsStatus == GpsStatus.NO_PERMISSION) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(R.string.permission_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = stringResource(R.string.permission_card_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRequestLocationPermission,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("grant_location_button")
                        ) {
                            Text(stringResource(R.string.permission_grant_btn))
                        }
                    }
                }
            }

            // Trip Action Controls
            val hasRecordedData = telemetry.elapsedSeconds > 0L || telemetry.distanceMeters >= 1.0 || telemetry.activeRoutePoints.isNotEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isRunning = telemetry.tripState == TripState.RUNNING
                val primaryText = when (telemetry.tripState) {
                    TripState.IDLE -> stringResource(R.string.trip_start)
                    TripState.RUNNING -> stringResource(R.string.trip_pause)
                    TripState.PAUSED -> stringResource(R.string.trip_resume)
                }
                Button(
                    onClick = onToggleTrip,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) accents.warningAmber else MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.background
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(52.dp)
                        .testTag("trip_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                if (hasRecordedData) {
                    Button(
                        onClick = {
                            onFinishAndSaveTrip { savedId ->
                                Toast.makeText(
                                    context,
                                    if (savedId != null) "Yolculuk geçmişe kaydedildi!" else "Kaydedilecek yeterli veri yok.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.connectedGreen,
                            contentColor = Color(0xFF06150E)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .height(52.dp)
                            .testTag("trip_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Kaydet",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onResetTrip,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, accents.cardBorder),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(52.dp)
                            .testTag("trip_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.trip_reset),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Live Route Breadcrumb Card (appears when recording or paused)
            AnimatedVisibility(visible = hasRecordedData) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(
                                        if (telemetry.tripState == TripState.RUNNING) accents.alertRed else accents.warningAmber,
                                        CircleShape
                                    )
                            )
                            Text(
                                text = if (telemetry.tripState == TripState.RUNNING) "Canlı Yol Kaydı" else "Duraklatılan Rota",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = "${telemetry.activeRoutePoints.size} GPS noktası",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RoutePathCanvas(
                        points = telemetry.activeRoutePoints,
                        isLiveRecording = telemetry.tripState == TripState.RUNNING,
                        showAttribution = true,
                        fallbackLat = telemetry.latitude,
                        fallbackLng = telemetry.longitude,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                    )
                }
            }

            // Past Trips Quick Entry Card
            Surface(
                onClick = onOpenTripsHistory,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .testTag("cockpit_trips_history_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(accents.warningContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = accents.warningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Geçmiş Yolculuklar",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val totalDist = uiState.tripsHistory.sumOf { it.distanceMeters }
                        Text(
                            text = if (uiState.tripsHistory.isEmpty()) {
                                "Kaydedilen rotaları ve sürüş özetlerini gör"
                            } else {
                                "${uiState.tripsHistory.size} yolculuk · Toplam ${NavigationHelper.formatDistance(totalDist, unit)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Trip Telemetry Metric Cards (2x2 + Altitude/Accuracy row)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryMetricCard(
                    icon = Icons.Rounded.Route,
                    label = stringResource(R.string.metric_distance),
                    value = NavigationHelper.formatDistance(telemetry.distanceMeters, unit),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricCard(
                    icon = Icons.Rounded.Timer,
                    label = stringResource(R.string.metric_duration),
                    value = NavigationHelper.formatDuration(telemetry.elapsedSeconds),
                    accent = accents.connectedGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryMetricCard(
                    icon = Icons.Rounded.Speed,
                    label = stringResource(R.string.metric_avg_speed),
                    value = NavigationHelper.formatSpeedDecimal(telemetry.averageSpeedMps, unit),
                    accent = accents.warningAmber,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricCard(
                    icon = Icons.Rounded.TrendingUp,
                    label = stringResource(R.string.metric_max_speed),
                    value = "${NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit)} ${unit.label}",
                    accent = if (NavigationHelper.formatSpeedInt(telemetry.maxSpeedMps, unit) > settings.speedLimitValue) {
                        accents.alertRed
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Altitude, Slope & Precision compact strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terrain,
                            contentDescription = stringResource(R.string.metric_altitude),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.metric_altitude),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = telemetry.altitudeMeters?.let { "${it.toInt()} m" } ?: "-- m",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "EĞİM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "%${String.format("%.1f", telemetry.slopePercent)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = when {
                                telemetry.slopePercent >= 4.5f -> accents.warningAmber
                                telemetry.slopePercent <= -4.5f -> accents.connectedGreen
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "GPS DOĞRULUK",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = telemetry.accuracyMeters?.let { "±${it.toInt()} m" } ?: "-- m",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun HudFocusOverlay(
    speedInt: Int,
    uiState: MainUiState,
    isOverLimit: Boolean,
    onExitHud: () -> Unit,
    onToggleTrip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalCockpitAccents.current
    val unit = uiState.settings.speedUnit

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp)
    ) {
        IconButton(
            onClick = onExitHud,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .testTag("hud_exit_button")
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = CircleShape
                )
        ) {
            Icon(
                imageVector = Icons.Rounded.FullscreenExit,
                contentDescription = stringResource(R.string.hud_exit),
                tint = Color.White
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            SpeedometerGauge(
                speedValue = speedInt,
                speedUnit = unit,
                speedLimit = uiState.settings.speedLimitValue,
                headingCardinal = uiState.telemetry.formattedHeadingCardinal(),
                headingDegrees = uiState.telemetry.formattedHeadingDegrees(),
                gaugeStyle = uiState.settings.gaugeStyle,
                distanceMeters = uiState.telemetry.distanceMeters,
                accelerationMps2 = uiState.telemetry.accelerationMps2,
                isHudCompact = true
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.metric_distance).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.LightGray
                    )
                    Text(
                        text = NavigationHelper.formatDistance(uiState.telemetry.distanceMeters, unit),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (isOverLimit) accents.alertRed else Color.White
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.metric_duration).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.LightGray
                    )
                    Text(
                        text = NavigationHelper.formatDuration(uiState.telemetry.elapsedSeconds),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }
            }

            Button(
                onClick = onToggleTrip,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("hud_trip_toggle_button")
            ) {
                Text(
                    text = if (uiState.telemetry.tripState == TripState.RUNNING) {
                        stringResource(R.string.trip_pause)
                    } else {
                        stringResource(R.string.trip_start)
                    }
                )
            }
        }
    }
}

private data class GpsBadgeStyle(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val container: Color
)

@Composable
private fun StatusPill(
    icon: ImageVector,
    text: String,
    accentColor: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.38f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                maxLines = 1,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TelemetryMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val accents = LocalCockpitAccents.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
