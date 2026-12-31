package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Brightness5
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cloud.CloudSyncUiState
import com.example.data.GpsStatus
import com.example.data.NavigationHelper
import com.example.data.SpeedUnit
import com.example.service.TripRecordingService
import com.example.ui.MainUiState
import com.example.ui.theme.LocalCockpitAccents
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    cloudSyncState: CloudSyncUiState,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onDriverNameChange: (String) -> Unit,
    onWelcomeMessageChange: (String) -> Unit,
    onWelcomeIncludeWeatherChange: (Boolean) -> Unit,
    onPreviewWelcome: (String, String, Boolean) -> Unit,
    onAssistantVoiceChange: (Boolean) -> Unit,
    onAssistantCommentaryChange: (Boolean) -> Unit,
    onSpeedUnitChange: (SpeedUnit) -> Unit,
    onSpeedLimitChange: (Int) -> Unit,
    onHapticChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onAutoRecordChange: (Boolean) -> Unit,
    onDayModeChange: (Boolean) -> Unit,
    onGaugeStyleChange: (com.example.data.GaugeStyle) -> Unit,
    onClusterThemeChange: (com.example.data.ClusterTheme) -> Unit,
    onClusterLayoutChange: (com.example.data.ClusterLayoutMode) -> Unit,
    onDriveProfileChange: (com.example.data.DriveProfile) -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accents = LocalCockpitAccents.current
    val settings = uiState.settings
    val scrollState = rememberScrollState()
    val hasPermission = uiState.telemetry.gpsStatus != GpsStatus.NO_PERMISSION
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasBgLocation by remember {
        mutableStateOf(TripRecordingService.hasBackgroundLocationPermission(context))
    }
    var hasNotificationPerm by remember {
        mutableStateOf(TripRecordingService.hasNotificationPermission(context))
    }
    var showNameDialog by remember { mutableStateOf(false) }
    var showWelcomeDialog by remember { mutableStateOf(false) }
    var showBgLocationDialog by remember { mutableStateOf(false) }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasBgLocation = granted || TripRecordingService.hasBackgroundLocationPermission(context)
        if (!hasBgLocation) {
            NavigationHelper.openAppSettings(context)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPerm = granted || TripRecordingService.hasNotificationPermission(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasBgLocation = TripRecordingService.hasBackgroundLocationPermission(context)
                hasNotificationPerm = TripRecordingService.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sliderRange = if (settings.speedUnit == SpeedUnit.KMH) 50f..180f else 30f..110f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Google Account & Automatic Cloud Backup Card
            SectionLabel("Google Hesabı & Bulut Yedekleme")
            CloudAccountCard(
                cloudSyncState = cloudSyncState,
                onSignIn = onGoogleSignIn,
                onSignOut = onGoogleSignOut,
                onSyncNow = onSyncCloudNow
            )

            // Assistant & Profile Section
            SectionLabel(stringResource(R.string.settings_assistant_section))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_driver_name),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = settings.driverName.ifBlank { stringResource(R.string.settings_driver_name_desc) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showNameDialog = true },
                            modifier = Modifier.testTag("settings_edit_name_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WavingHand,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Karşılama Mesajı",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = settings.welcomeMessage.ifBlank { "Otomatik (saate göre)" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                onPreviewWelcome(
                                    settings.driverName,
                                    settings.welcomeMessage,
                                    settings.welcomeIncludeWeather
                                )
                            },
                            modifier = Modifier.testTag("settings_preview_welcome_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Karşılamayı Dinle",
                                tint = accents.connectedGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = { showWelcomeDialog = true },
                            modifier = Modifier.testTag("settings_edit_welcome_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Karşılama Mesajını Düzenle",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )

                    ToggleRow(
                        icon = Icons.Rounded.WbSunny,
                        title = "Karşılamada Hava Durumu",
                        subtitle = "Hitap ve mesajdan sonra kısa hava durumu bilgisini ekle",
                        checked = settings.welcomeIncludeWeather,
                        onCheckedChange = onWelcomeIncludeWeatherChange,
                        testTag = "welcome_weather_switch"
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )

                    ToggleRow(
                        icon = Icons.Rounded.VolumeUp,
                        title = stringResource(R.string.settings_voice_label),
                        subtitle = stringResource(R.string.settings_voice_desc),
                        checked = settings.assistantVoiceEnabled,
                        onCheckedChange = onAssistantVoiceChange,
                        testTag = "voice_assistant_switch"
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )

                    ToggleRow(
                        icon = Icons.Rounded.Campaign,
                        title = stringResource(R.string.settings_auto_comment_label),
                        subtitle = stringResource(R.string.settings_auto_comment_desc),
                        checked = settings.assistantCommentaryEnabled,
                        onCheckedChange = onAssistantCommentaryChange,
                        testTag = "auto_comment_switch"
                    )
                }
            }

            // Speed & Alerts Section
            SectionLabel(stringResource(R.string.settings_speed_section))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Speed Unit Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_unit_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpeedUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = settings.speedUnit == unit,
                                    onClick = { onSpeedUnitChange(unit) },
                                    label = { Text(unit.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("unit_chip_${unit.name.lowercase()}")
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )

                    // Speed limit slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_limit_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${settings.speedLimitValue} ${settings.speedUnit.label}",
                            style = MaterialTheme.typography.titleMedium,
                            color = accents.warningAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.speedLimitValue.toFloat().coerceIn(sliderRange),
                        onValueChange = { onSpeedLimitChange((it / 5f).toInt() * 5) },
                        valueRange = sliderRange,
                        colors = SliderDefaults.colors(
                            thumbColor = accents.warningAmber,
                            activeTrackColor = accents.warningAmber
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_limit_slider")
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = accents.cardBorder
                    )

                    ToggleRow(
                        icon = Icons.Rounded.Vibration,
                        title = stringResource(R.string.settings_haptic_label),
                        subtitle = stringResource(R.string.settings_haptic_desc),
                        checked = settings.hapticWarningEnabled,
                        onCheckedChange = onHapticChange,
                        testTag = "haptic_switch"
                    )
                }
            }

            // Display & Driving Section
            SectionLabel(stringResource(R.string.settings_display_section))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ToggleRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = stringResource(R.string.settings_keep_on_label),
                        subtitle = stringResource(R.string.settings_keep_on_desc),
                        checked = settings.keepScreenOn,
                        onCheckedChange = onKeepScreenOnChange,
                        testTag = "keep_screen_on_switch"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )
                    ToggleRow(
                        icon = Icons.Rounded.DirectionsCar,
                        title = stringResource(R.string.settings_auto_record_label),
                        subtitle = stringResource(R.string.settings_auto_record_desc),
                        checked = settings.autoRecordOnCarConnect,
                        onCheckedChange = onAutoRecordChange,
                        testTag = "auto_record_car_switch"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = accents.cardBorder
                    )
                    ToggleRow(
                        icon = Icons.Rounded.Brightness5,
                        title = stringResource(R.string.settings_theme_label),
                        subtitle = stringResource(R.string.settings_theme_desc),
                        checked = settings.dayModeEnabled,
                        onCheckedChange = onDayModeChange,
                        testTag = "day_mode_switch"
                    )
                }
            }

            // Android Auto Ekran & Tema Section
            SectionLabel("Android Auto Ekran & Tema")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Sürüş Profili (Düzen + Tema)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.DriveProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = settings.driveProfile == profile,
                                onClick = { onDriveProfileChange(profile) },
                                label = { Text(profile.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = accents.cardBorder)

                    Text(
                        text = "Ekran Düzeni",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.ClusterLayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.clusterLayoutMode == mode,
                                onClick = { onClusterLayoutChange(mode) },
                                label = { Text(mode.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = accents.cardBorder)

                    Text(
                        text = "Renk Teması",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.ClusterTheme.entries.forEach { theme ->
                            FilterChip(
                                selected = settings.clusterTheme == theme,
                                onClick = { onClusterThemeChange(theme) },
                                label = { Text(theme.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = accents.cardBorder)

                    Text(
                        text = "Kadran Stili (7 Seçenek)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.GaugeStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.gaugeStyle == style,
                                onClick = { onGaugeStyleChange(style) },
                                label = { Text(style.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }
            }

            // Permissions Section
            SectionLabel(stringResource(R.string.settings_permissions_section))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = if (hasPermission) accents.connectedGreen else accents.warningAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_location_status),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = if (hasPermission) {
                                stringResource(R.string.settings_granted)
                            } else {
                                stringResource(R.string.settings_denied)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (hasPermission) accents.connectedGreen else accents.warningAmber
                        )
                    }

                    HorizontalDivider(color = accents.cardBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = if (hasBgLocation) accents.connectedGreen else accents.warningAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.settings_background_location_status),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.settings_background_location_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = if (hasBgLocation) {
                                stringResource(R.string.settings_granted)
                            } else {
                                stringResource(R.string.settings_denied)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (hasBgLocation) accents.connectedGreen else accents.warningAmber
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        HorizontalDivider(color = accents.cardBorder)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Notifications,
                                    contentDescription = null,
                                    tint = if (hasNotificationPerm) accents.connectedGreen else accents.warningAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.settings_notification_status),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (hasNotificationPerm) {
                                    stringResource(R.string.settings_granted)
                                } else {
                                    stringResource(R.string.settings_denied)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (hasNotificationPerm) accents.connectedGreen else accents.warningAmber
                            )
                        }
                    }

                    if (!hasPermission) {
                        Button(
                            onClick = onRequestLocationPermission,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_request_location_button")
                        ) {
                            Text(stringResource(R.string.permission_grant_btn))
                        }
                    } else if (!hasBgLocation) {
                        Button(
                            onClick = { showBgLocationDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_request_bg_location_button")
                        ) {
                            Text(stringResource(R.string.settings_background_location_btn))
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPerm) {
                        OutlinedButton(
                            onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_request_notifications_button")
                        ) {
                            Text(stringResource(R.string.settings_notification_btn))
                        }
                    }

                    OutlinedButton(
                        onClick = { NavigationHelper.openAppSettings(context) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_system_settings_button")
                    ) {
                        Text(stringResource(R.string.settings_open_app_settings))
                    }
                }
            }

            // About Section
            SectionLabel(stringResource(R.string.settings_about_section))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.settings_version),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showNameDialog) {
        var nameVal by remember(settings.driverName) { mutableStateOf(settings.driverName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(R.string.settings_driver_name)) },
            text = {
                OutlinedTextField(
                    value = nameVal,
                    onValueChange = { nameVal = it },
                    label = { Text("Hitap (Örn: Hakan Bey, Kaptan)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDriverNameChange(nameVal.trim())
                    showNameDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showWelcomeDialog) {
        var msgVal by remember(settings.welcomeMessage) { mutableStateOf(settings.welcomeMessage) }
        AlertDialog(
            onDismissRequest = { showWelcomeDialog = false },
            title = { Text("Karşılama Mesajı") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Android Auto bağlanınca önce hitap, kısa bir esin ardından bu mesaj seslendirilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.ai.DriveAnnouncer.WELCOME_PRESETS.forEach { (label, preset) ->
                            FilterChip(
                                selected = msgVal.trim() == preset,
                                onClick = { msgVal = preset },
                                label = { Text(label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = msgVal,
                        onValueChange = { if (it.length <= 180) msgVal = it },
                        label = { Text("Özel mesaj (boşsa saate göre otomatik)") },
                        placeholder = { Text("Örn: Yolunuz açık olsun!") },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("welcome_message_input")
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "1. Hitap: ${settings.driverName.ifBlank { "(boş — atlanır)" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "2. Mesaj: ${msgVal.trim().ifBlank { "Otomatik (Günaydın / İyi günler / İyi akşamlar)" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onPreviewWelcome(
                                settings.driverName,
                                msgVal,
                                settings.welcomeIncludeWeather
                            )
                        },
                        modifier = Modifier.testTag("dialog_preview_welcome_button")
                    ) {
                        Text("Dinle")
                    }
                    Button(
                        onClick = {
                            onWelcomeMessageChange(msgVal.trim())
                            showWelcomeDialog = false
                        },
                        modifier = Modifier.testTag("dialog_save_welcome_button")
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showWelcomeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBgLocationDialog) {
        AlertDialog(
            onDismissRequest = { showBgLocationDialog = false },
            title = { Text(stringResource(R.string.settings_background_dialog_title)) },
            text = { Text(stringResource(R.string.settings_background_dialog_desc)) },
            confirmButton = {
                Button(onClick = {
                    showBgLocationDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else {
                        NavigationHelper.openAppSettings(context)
                    }
                }) {
                    Text(stringResource(R.string.settings_background_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBgLocationDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun CloudAccountCard(
    cloudSyncState: CloudSyncUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSyncNow: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_account_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (cloudSyncState.isSignedIn) accents.connectedGreen.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = when {
                        cloudSyncState.isSignedIn && cloudSyncState.errorMessage == null -> Icons.Rounded.CloudDone
                        cloudSyncState.isSignedIn -> Icons.Rounded.CloudOff
                        else -> Icons.Rounded.AccountCircle
                    },
                    contentDescription = null,
                    tint = when {
                        cloudSyncState.isSignedIn && cloudSyncState.errorMessage == null -> accents.connectedGreen
                        cloudSyncState.isSignedIn -> accents.warningAmber
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (cloudSyncState.isSignedIn) {
                            cloudSyncState.displayName?.takeIf { it.isNotBlank() } ?: "Google Hesabı Bağlı"
                        } else {
                            "Ayarlarını & Yolculuklarını Yedekle"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (cloudSyncState.isSignedIn) {
                            val emailText = cloudSyncState.email.orEmpty()
                            val syncInfo = when {
                                cloudSyncState.isSyncing -> "Eşitleniyor…"
                                cloudSyncState.lastSyncedAtMs > 0L ->
                                    "Son eşitleme ${timeFormatter.format(Date(cloudSyncState.lastSyncedAtMs))} · ${cloudSyncState.syncedTripCount} yolculuk"
                                else -> "${cloudSyncState.syncedTripCount} yolculuk bulutta"
                            }
                            if (emailText.isNotBlank()) "$emailText\n$syncInfo" else syncInfo
                        } else {
                            "Google ile giriş yap; kadran, tema, kısayollar, rekorlar ve geçmiş yolculukların otomatik kaydedilsin."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!cloudSyncState.errorMessage.isNullOrBlank()) {
                Text(
                    text = cloudSyncState.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = accents.alertRed
                )
            }

            if (cloudSyncState.isSignedIn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !cloudSyncState.isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cloud_sync_now_button")
                    ) {
                        if (cloudSyncState.isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Şimdi Eşitle")
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("google_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = "Çıkış Yap",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Çıkış")
                    }
                }
            } else {
                Button(
                    onClick = onSignIn,
                    enabled = !cloudSyncState.isSigningIn,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (cloudSyncState.isSigningIn) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Google ile Giriş Yap")
                    }
                }
            }
        }
    }
}
