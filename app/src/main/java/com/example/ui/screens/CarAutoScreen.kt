package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.layout.aspectRatio
import com.example.car.WidescreenClusterRenderer
import com.example.data.GaugeStyle
import com.example.R
import com.example.data.CarConnectionStatus
import com.example.data.NavigationHelper
import com.example.data.PoiCategory
import com.example.data.TripState
import com.example.data.YolKokpitCatalog
import com.example.ui.MainUiState
import com.example.ui.theme.LocalCockpitAccents
import com.example.ui.theme.SoftViolet

private sealed interface PreviewTemplate {
    data object CockpitPane : PreviewTemplate
    data object GridHome : PreviewTemplate
    data class CategoryList(val category: PoiCategory) : PreviewTemplate
    data object AssistantPane : PreviewTemplate
    data object SavedList : PreviewTemplate
    data object TripPane : PreviewTemplate
}

@Composable
fun CarAutoScreen(
    uiState: MainUiState,
    onToggleTrip: () -> Unit,
    onResetTrip: () -> Unit,
    onGaugeStyleChange: (GaugeStyle) -> Unit,
    onOpenTripsHistory: () -> Unit,
    onOpenPlaces: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val navErrorText = stringResource(R.string.car_nav_error)
    val accents = LocalCockpitAccents.current
    val scrollState = rememberScrollState()
    var previewScreen by remember { mutableStateOf<PreviewTemplate>(PreviewTemplate.CockpitPane) }

    val connectionStatus = uiState.telemetry.carConnectionStatus
    val isConnected = connectionStatus != CarConnectionStatus.NOT_CONNECTED

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Hero with live CarConnection status
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_auto_highway_1797791274760),
                    contentDescription = "Android Auto otoyol illüstrasyonu",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.88f),
                                    Color.Black.copy(alpha = 0.45f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .background(
                                color = if (isConnected) accents.connectedContainer else Color.Black.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isConnected) accents.connectedGreen else Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    color = if (isConnected) accents.connectedGreen else accents.warningAmber,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = when (connectionStatus) {
                                CarConnectionStatus.ANDROID_AUTO_PROJECTION -> stringResource(R.string.status_auto_connected)
                                CarConnectionStatus.AUTOMOTIVE_OS -> stringResource(R.string.status_auto_native)
                                CarConnectionStatus.NOT_CONNECTED -> stringResource(R.string.status_auto_disconnected)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConnected) accents.connectedGreen else Color.White
                        )
                    }

                    Text(
                        text = stringResource(R.string.auto_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.auto_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }

            // Interactive Android Auto Head-Unit Template Preview
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.auto_preview_badge),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "API 5+",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.auto_preview_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Head Unit Frame (styled like an automotive infotainment widescreen)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("android_auto_preview_frame"),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0D1117),
                border = BorderStroke(2.dp, Color(0xFF2B3442))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Simulated Android Auto template header bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (previewScreen != PreviewTemplate.CockpitPane) {
                                IconButton(
                                    onClick = { previewScreen = PreviewTemplate.CockpitPane },
                                    modifier = Modifier.testTag("preview_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Geri",
                                        tint = Color.White
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DirectionsCar,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            val title = when (val s = previewScreen) {
                                PreviewTemplate.CockpitPane -> stringResource(R.string.car_home_title)
                                PreviewTemplate.GridHome -> "YolKokpit Menü"
                                is PreviewTemplate.CategoryList -> s.category.title
                                PreviewTemplate.AssistantPane -> stringResource(R.string.car_cat_assistant)
                                PreviewTemplate.SavedList -> stringResource(R.string.car_cat_saved)
                                PreviewTemplate.TripPane -> stringResource(R.string.car_trip_title)
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }

                        if (previewScreen == PreviewTemplate.CockpitPane) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = onOpenTripsHistory,
                                    modifier = Modifier.testTag("preview_action_history")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = "Geçmiş yolculuklar",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { previewScreen = PreviewTemplate.GridHome },
                                    modifier = Modifier.testTag("preview_action_menu")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GridView,
                                        contentDescription = "Menü",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Body mirroring real Car App Library screens
                    when (val screen = previewScreen) {
                        PreviewTemplate.CockpitPane -> {
                            val unit = uiState.settings.speedUnit
                            val previewTelemetry = remember(uiState.telemetry, uiState.settings.gaugeStyle) {
                                if (uiState.telemetry.currentSpeedMps > 1f) uiState.telemetry
                                else uiState.telemetry.copy(
                                    currentSpeedMps = 26f,
                                    slopePercent = 1.8f,
                                    gpsStatus = com.example.data.GpsStatus.ACTIVE
                                )
                            }
                            val clusterBmp = remember(
                                previewTelemetry,
                                uiState.settings.gaugeStyle,
                                unit,
                                uiState.settings.speedLimitValue,
                                uiState.assistant.latestMessage
                            ) {
                                WidescreenClusterRenderer.renderPreviewBitmap(
                                    context = context,
                                    telemetry = previewTelemetry,
                                    style = uiState.settings.gaugeStyle,
                                    unit = unit,
                                    speedLimit = uiState.settings.speedLimitValue,
                                    latestAiMessage = uiState.assistant.latestMessage
                                ).asImageBitmap()
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Image(
                                    bitmap = clusterBmp,
                                    contentDescription = "Tam ekran Android Auto kokpit önizlemesi",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 8.8f)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onToggleTrip,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.telemetry.tripState == TripState.RUNNING) Icons.Rounded.Pause else Icons.Rounded.FiberManualRecord,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text(
                                            if (uiState.telemetry.tripState == TripState.RUNNING) "Duraklat" else "Kaydet",
                                            maxLines = 1
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onGaugeStyleChange(uiState.settings.gaugeStyle.next()) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text(uiState.settings.gaugeStyle.displayName, color = Color.White, maxLines = 1)
                                    }
                                }
                            }
                        }

                        PreviewTemplate.GridHome -> {
                            val tiles = listOf(
                                Triple("Akaryakıt", Icons.Rounded.LocalGasStation, accents.warningAmber) to {
                                    previewScreen = PreviewTemplate.CategoryList(YolKokpitCatalog.categories[0])
                                },
                                Triple("Şarj İst.", Icons.Rounded.EvStation, accents.connectedGreen) to {
                                    previewScreen = PreviewTemplate.CategoryList(YolKokpitCatalog.categories[1])
                                },
                                Triple("Otopark", Icons.Rounded.LocalParking, MaterialTheme.colorScheme.primary) to {
                                    previewScreen = PreviewTemplate.CategoryList(YolKokpitCatalog.categories[2])
                                },
                                Triple("Asistan", Icons.Rounded.AutoAwesome, MaterialTheme.colorScheme.primary) to {
                                    previewScreen = PreviewTemplate.AssistantPane
                                },
                                Triple("Kayıtlı", Icons.Rounded.Star, accents.warningAmber) to {
                                    previewScreen = PreviewTemplate.SavedList
                                },
                                Triple("Kokpit", Icons.Rounded.Speed, MaterialTheme.colorScheme.primary) to {
                                    previewScreen = PreviewTemplate.TripPane
                                }
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                tiles.chunked(3).forEach { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        row.forEach { (meta, action) ->
                                            Surface(
                                                onClick = action,
                                                shape = RoundedCornerShape(14.dp),
                                                color = Color(0xFF18202C),
                                                border = BorderStroke(1.dp, Color(0xFF283446)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("preview_tile_${meta.first.lowercase().replace(" ", "_")}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = meta.second,
                                                        contentDescription = meta.first,
                                                        tint = meta.third,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                    Text(
                                                        text = meta.first,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is PreviewTemplate.CategoryList -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                screen.category.subQueries.forEach { sub ->
                                    Surface(
                                        onClick = {
                                            val ok = NavigationHelper.launchPhoneNavigation(context, sub.query)
                                            if (!ok) {
                                                Toast.makeText(
                                                    context,
                                                    navErrorText,
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF18202C),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = sub.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Color.White
                                            )
                                            Text(
                                                text = sub.subtitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        PreviewTemplate.AssistantPane -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF18202C),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = uiState.assistant.latestMessage?.eventType?.titleTr
                                            ?: stringResource(R.string.car_assistant_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = uiState.assistant.latestMessage?.text
                                            ?: "Hoş geldin! Araç ekranından tek dokunuşla esprili karşılama veya trafik yorumu alabilirsin.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }

                        PreviewTemplate.SavedList -> {
                            val saved = uiState.settings.allShortcuts.filter { it.address.isNotBlank() }
                            if (saved.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.car_no_saved_address),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    saved.forEach { sc ->
                                        Surface(
                                            onClick = { NavigationHelper.launchPhoneNavigation(context, sc.address) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF18202C),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(sc.label, style = MaterialTheme.typography.labelLarge, color = Color.White)
                                                Text(
                                                    sc.address,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = Color(0xFF94A3B8),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        PreviewTemplate.TripPane -> {
                            val unit = uiState.settings.speedUnit
                            val speed = NavigationHelper.formatSpeedInt(uiState.telemetry.currentSpeedMps, unit)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFF18202C),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "$speed ${unit.label} · Yön: ${uiState.telemetry.formattedHeadingCardinal()} (${uiState.telemetry.formattedHeadingDegrees()})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Mesafe: ${NavigationHelper.formatDistance(uiState.telemetry.distanceMeters, unit)} · Süre: ${NavigationHelper.formatDuration(uiState.telemetry.elapsedSeconds)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onToggleTrip,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            if (uiState.telemetry.tripState == TripState.RUNNING) {
                                                stringResource(R.string.car_action_pause)
                                            } else {
                                                stringResource(R.string.car_action_start)
                                            }
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onResetTrip,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.car_action_reset), color = Color.White)
                                    }
                                }
                            }
                        }
                    }

                    // Bottom dock hint
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF070A0F))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "GridTemplate · ListTemplate · PaneTemplate",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF64748B)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Build, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(14.dp))
                            Icon(Icons.Rounded.LocalHospital, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Quick Routes & Saved Places shortcut (Ev / İş / Favori / POI)
            Surface(
                onClick = onOpenPlaces,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("car_auto_open_places_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hızlı Rotalar & Kayıtlı Adresler",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Ev, İş, Favori ve yakındaki akaryakıt / şarj noktaları",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Setup Guide Cards
            Text(
                text = stringResource(R.string.auto_setup_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            SetupGuideCard(
                icon = Icons.Rounded.Cable,
                text = stringResource(R.string.auto_setup_usb),
                accent = MaterialTheme.colorScheme.primary
            )
            SetupGuideCard(
                icon = Icons.Rounded.Wifi,
                text = stringResource(R.string.auto_setup_wireless),
                accent = accents.connectedGreen
            )
            SetupGuideCard(
                icon = Icons.Rounded.DeveloperMode,
                text = stringResource(R.string.auto_setup_dhu),
                accent = accents.warningAmber
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SetupGuideCard(
    icon: ImageVector,
    text: String,
    accent: Color
) {
    val accents = LocalCockpitAccents.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
