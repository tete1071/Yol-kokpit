package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DriveTelemetry
import com.example.data.NavigationHelper
import com.example.data.SpeedUnit
import com.example.data.TripState
import com.example.data.db.TripEntity
import com.example.ui.MainUiState
import com.example.ui.components.RoutePathCanvas
import com.example.ui.theme.LocalCockpitAccents
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TripsScreen(
    uiState: MainUiState,
    showBackButton: Boolean = false,
    onBack: () -> Unit,
    onToggleTrip: () -> Unit,
    onFinishAndSaveTrip: ((Long?) -> Unit) -> Unit,
    onRenameTrip: (Long, String) -> Unit,
    onDeleteTrip: (Long) -> Unit,
    onClearAllTrips: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accents = LocalCockpitAccents.current
    val unit = uiState.settings.speedUnit
    val trips = uiState.tripsHistory
    val telemetry = uiState.telemetry
    val hasActiveRecording = telemetry.tripState != TripState.IDLE ||
        telemetry.elapsedSeconds > 0L ||
        telemetry.distanceMeters >= 1.0

    var selectedTrip by remember { mutableStateOf<TripEntity?>(null) }
    var renameTarget by remember { mutableStateOf<TripEntity?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedTrip != null || showBackButton) {
        if (selectedTrip != null) {
            selectedTrip = null
        } else if (showBackButton) {
            onBack()
        }
    }

    val activeDetail = selectedTrip?.let { current ->
        trips.firstOrNull { it.id == current.id }
    }

    if (activeDetail != null) {
        TripDetailView(
            trip = activeDetail,
            unit = unit,
            onBack = { selectedTrip = null },
            onRenameClick = { renameTarget = activeDetail },
            onDeleteClick = {
                onDeleteTrip(activeDetail.id)
                selectedTrip = null
            },
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (showBackButton) 12.dp else 20.dp,
                            end = 12.dp,
                            top = 12.dp,
                            bottom = 8.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("trips_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Geri",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Geçmiş Yolculuklar",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Harita rotaları, mesafe ve sürüş süreleri",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (trips.isNotEmpty()) {
                        IconButton(
                            onClick = { confirmClearAll = true },
                            modifier = Modifier.testTag("trips_clear_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Tümünü temizle",
                                tint = accents.alertRed
                            )
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Summary Strip (Trips count, total km, total minutes/hours)
                    item {
                        val totalDistance = trips.sumOf { it.distanceMeters }
                        val totalSeconds = trips.sumOf { it.durationSeconds }
                        val longestMeters = trips.maxOfOrNull { it.distanceMeters } ?: 0.0
                        val topSpeedMps = maxOf(
                            uiState.settings.allTimeTopSpeedMps,
                            trips.maxOfOrNull { it.maxSpeedMps } ?: 0f
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SummaryStatPill(
                                    label = "YOLCULUK",
                                    value = "${trips.size}",
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(0.85f)
                                )
                                SummaryStatPill(
                                    label = "TOPLAM KM",
                                    value = NavigationHelper.formatDistance(totalDistance, unit),
                                    accent = accents.connectedGreen,
                                    modifier = Modifier.weight(1.25f)
                                )
                                SummaryStatPill(
                                    label = "TOPLAM SÜRE",
                                    value = NavigationHelper.formatDurationMinutesTr(totalSeconds),
                                    accent = accents.warningAmber,
                                    modifier = Modifier.weight(1.2f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SummaryStatPill(
                                    label = "EN UZUN",
                                    value = NavigationHelper.formatDistance(longestMeters, unit),
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryStatPill(
                                    label = "EN YÜKSEK",
                                    value = if (topSpeedMps >= 1f) {
                                        "${NavigationHelper.formatSpeedInt(topSpeedMps, unit)} ${unit.label}"
                                    } else "—",
                                    accent = accents.alertRed,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryStatPill(
                                    label = "EN İYİ 0–100",
                                    value = uiState.settings.formattedBestZeroToHundred(),
                                    accent = accents.connectedGreen,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Active Live Recording Card (shown whenever Android Auto or phone is recording)
                    if (hasActiveRecording) {
                        item {
                            ActiveRecordingMapCard(
                                telemetry = telemetry,
                                unit = unit,
                                onToggleTrip = onToggleTrip,
                                onSaveClick = {
                                    onFinishAndSaveTrip { savedId ->
                                        Toast.makeText(
                                            context,
                                            if (savedId != null) {
                                                "Yolculuk Geçmiş'e kaydedildi!"
                                            } else {
                                                "Kaydedilecek yeterli veri yok."
                                            },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }

                    if (trips.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, accents.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 34.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Text(
                                        text = "Henüz kayıtlı yolculuk yok",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "Telefon Android Auto’ya bağlandığında yol kaydı otomatik başlar. Bağlantı kesildiğinde veya 'Kaydet' dediğinde rotan haritada çizili olarak, kaç km ve kaç dakikada gittiğinle birlikte burada saklanır.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(trips, key = { it.id }) { trip ->
                            TripHistoryCard(
                                trip = trip,
                                unit = unit,
                                onClick = { selectedTrip = trip },
                                onRename = { renameTarget = trip },
                                onDelete = { onDeleteTrip(trip.id) }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Yolculuğu Yeniden Adlandır") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Yolculuk Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameTrip(target.id, text)
                    renameTarget = null
                }) {
                    Text("Kaydet")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("İptal")
                }
            }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Tüm Geçmiş Silinsin mi?") },
            text = { Text("Kaydedilen tüm GPS rotaları ve sürüş özetleri cihazdan kalıcı olarak silinecek.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = accents.alertRed),
                    onClick = {
                        onClearAllTrips()
                        confirmClearAll = false
                    }
                ) {
                    Text("Hepsini Sil")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("İptal")
                }
            }
        )
    }
}

@Composable
private fun ActiveRecordingMapCard(
    telemetry: DriveTelemetry,
    unit: SpeedUnit,
    onToggleTrip: () -> Unit,
    onSaveClick: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val isRunning = telemetry.tripState == TripState.RUNNING
    val statusColor = if (isRunning) accents.alertRed else accents.warningAmber

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, statusColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trips_active_recording_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(statusColor, CircleShape)
                    )
                    Text(
                        text = if (isRunning) "Canlı Yol Kaydı Aktif" else "Kayıt Duraklatıldı",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${NavigationHelper.formatDistance(telemetry.distanceMeters, unit)} · ${NavigationHelper.formatDurationMinutesTr(telemetry.elapsedSeconds)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            RoutePathCanvas(
                points = telemetry.activeRoutePoints,
                isLiveRecording = isRunning,
                showAttribution = true,
                fallbackLat = telemetry.latitude,
                fallbackLng = telemetry.longitude,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleTrip,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRunning) "Duraklat" else "Devam")
                }
                Button(
                    onClick = onSaveClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.connectedGreen,
                        contentColor = Color(0xFF06150E)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("trips_save_active_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kaydet")
                }
            }
        }
    }
}

@Composable
private fun TripDetailView(
    trip: TripEntity,
    unit: SpeedUnit,
    onBack: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalCockpitAccents.current
    val points = remember(trip.id, trip.encodedRoute) { trip.decodePoints() }
    val dateFmt = remember { SimpleDateFormat("d MMMM yyyy · HH:mm", Locale("tr", "TR")) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri")
                        }
                        Column {
                            Text(
                                text = trip.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dateFmt.format(Date(trip.startTimeMs)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row {
                        IconButton(onClick = onRenameClick) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Yeniden adlandır", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onDeleteClick) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Sil", tint = accents.alertRed)
                        }
                    }
                }
            }

            item {
                RoutePathCanvas(
                    points = points,
                    strokeWidth = 5.dp,
                    cornerRadius = 24.dp,
                    showAttribution = true,
                    fallbackLat = trip.startLat,
                    fallbackLng = trip.startLng,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricCard(
                        icon = Icons.Rounded.Route,
                        label = "Mesafe",
                        value = NavigationHelper.formatDistance(trip.distanceMeters, unit),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricCard(
                        icon = Icons.Rounded.Timer,
                        label = "Süre",
                        value = NavigationHelper.formatDurationMinutesTr(trip.durationSeconds),
                        subValue = NavigationHelper.formatDuration(trip.durationSeconds),
                        accent = accents.connectedGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricCard(
                        icon = Icons.Rounded.Speed,
                        label = "Ort. Hız",
                        value = NavigationHelper.formatSpeedDecimal(trip.avgSpeedMps, unit),
                        accent = accents.warningAmber,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricCard(
                        icon = Icons.Rounded.TrendingUp,
                        label = "Maks. Hız",
                        value = "${NavigationHelper.formatSpeedInt(trip.maxSpeedMps, unit)} ${unit.label}",
                        accent = accents.alertRed,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, accents.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("TIRMANIŞ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${trip.elevationGainMeters.toInt()} m", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("SERT FREN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${trip.hardBrakeCount}", style = MaterialTheme.typography.titleMedium, color = accents.alertRed)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("ANİ GAZ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${trip.hardAccelCount}", style = MaterialTheme.typography.titleMedium, color = accents.warningAmber)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("GPS NOKTA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${trip.routePointsCount}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TripHistoryCard(
    trip: TripEntity,
    unit: SpeedUnit,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val points = remember(trip.id, trip.encodedRoute) { trip.decodePoints() }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trip_card_${trip.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RoutePathCanvas(
                points = points,
                strokeWidth = 3.dp,
                cornerRadius = 14.dp,
                showEmptyLabel = false,
                fallbackLat = trip.startLat,
                fallbackLng = trip.startLng,
                modifier = Modifier.size(78.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${NavigationHelper.formatDistance(trip.distanceMeters, unit)} · ${NavigationHelper.formatDurationMinutesTr(trip.durationSeconds)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Ort: ${NavigationHelper.formatSpeedDecimal(trip.avgSpeedMps, unit)} · Maks: ${NavigationHelper.formatSpeedInt(trip.maxSpeedMps, unit)} ${unit.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column {
                IconButton(onClick = onRename) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Yeniden adlandır",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Sil",
                        tint = accents.alertRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DetailMetricCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    subValue: String? = null
) {
    val accents = LocalCockpitAccents.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subValue != null) {
                Text(subValue, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
