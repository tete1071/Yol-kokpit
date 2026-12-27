package com.example

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.data.NavigationHelper
import com.example.ui.MainViewModel
import com.example.ui.components.WelcomeNameDialog
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.CarAutoScreen
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.PlacesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TripsScreen
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.YolKokpitTheme

private object Routes {
    const val COCKPIT = "cockpit"
    const val ASSISTANT = "assistant"
    const val PLACES = "places"
    const val CAR_AUTO = "car_auto"
    const val SETTINGS = "settings"
    const val TRIPS = "trips"
}

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topDestinations = listOf(
    NavDestination(
        route = Routes.COCKPIT,
        labelRes = R.string.nav_cockpit,
        selectedIcon = Icons.Rounded.Speed,
        unselectedIcon = Icons.Outlined.Speed,
        testTag = "nav_cockpit"
    ),
    NavDestination(
        route = Routes.TRIPS,
        labelRes = R.string.nav_trips,
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_trips"
    ),
    NavDestination(
        route = Routes.ASSISTANT,
        labelRes = R.string.nav_assistant,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_assistant"
    ),
    NavDestination(
        route = Routes.CAR_AUTO,
        labelRes = R.string.nav_car_auto,
        selectedIcon = Icons.Rounded.DirectionsCar,
        unselectedIcon = Icons.Outlined.DirectionsCar,
        testTag = "nav_car_auto"
    ),
    NavDestination(
        route = Routes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(ObsidianBackground.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianBackground.toArgb())
        )
        handleAutoStartIntent(intent)
        setContent {
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.settings.keepScreenOn) {
                if (uiState.settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(uiState.settings.dayModeEnabled) {
                val style = if (uiState.settings.dayModeEnabled) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            YolKokpitTheme(dayMode = uiState.settings.dayModeEnabled) {
                YolKokpitAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutoStartIntent(intent)
    }

    private fun handleAutoStartIntent(intent: android.content.Intent?) {
        val shouldStart = intent?.getBooleanExtra(
            com.example.service.TripRecordingService.EXTRA_AUTO_START_FROM_NOTIFICATION,
            false
        ) == true
        if (!shouldStart) return
        intent.removeExtra(com.example.service.TripRecordingService.EXTRA_AUTO_START_FROM_NOTIFICATION)
        val repo = com.example.data.DriveTelemetryRepository.getInstance(applicationContext)
        if (repo.hasLocationPermission()) {
            com.example.service.TripRecordingService.startServiceSafely(
                applicationContext,
                com.example.service.TripRecordingService.ACTION_START_RECORDING
            )
            repo.startTracking()
            repo.startAutoRecordingIfIdle()
        }
    }
}

@Composable
private fun YolKokpitAppRoot(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.COCKPIT

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.startTracking()
    }

    val requestLocationPermissions: () -> Unit = {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.startTracking()
                Lifecycle.Event.ON_STOP -> viewModel.stopTracking()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var lastHapticTime by remember { mutableLongStateOf(0L) }
    val currentSpeedInt = NavigationHelper.formatSpeedInt(
        uiState.telemetry.currentSpeedMps,
        uiState.settings.speedUnit
    )
    LaunchedEffect(currentSpeedInt, uiState.settings.speedLimitValue, uiState.settings.hapticWarningEnabled) {
        if (uiState.settings.hapticWarningEnabled && currentSpeedInt > uiState.settings.speedLimitValue) {
            val now = System.currentTimeMillis()
            if (now - lastHapticTime > 6000L) {
                lastHapticTime = now
                triggerWarningVibration(context)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.autoSavedNotifications.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val startupAuthScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val cm = androidx.credentials.CredentialManager.create(context)
        com.example.cloud.attemptAutoSignIn(
            context = context,
            credentialManager = cm,
            scope = startupAuthScope,
            onAuthSuccess = { viewModel.syncCloudNow() },
            onUnauthenticated = {}
        )
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val hideNavChrome = uiState.hudModeEnabled && currentRoute == Routes.COCKPIT

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useNavigationRail && !hideNavChrome) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail && !hideNavChrome) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.COCKPIT
                    ) {
                        composable(Routes.COCKPIT) {
                            CockpitScreen(
                                uiState = uiState,
                                onRequestLocationPermission = requestLocationPermissions,
                                onToggleTrip = viewModel::toggleTrip,
                                onFinishAndSaveTrip = viewModel::finishAndSaveTrip,
                                onResetTrip = viewModel::resetTrip,
                                onGaugeStyleChange = viewModel::setGaugeStyle,
                                onToggleHud = viewModel::toggleHudMode,
                                onExitHud = viewModel::exitHudMode,
                                onOpenCarHub = { navigateTo(Routes.CAR_AUTO) },
                                onOpenAssistant = { navigateTo(Routes.ASSISTANT) },
                                onOpenTripsHistory = { navigateTo(Routes.TRIPS) },
                                onSpeakText = viewModel::speakText
                            )
                        }
                        composable(Routes.ASSISTANT) {
                            val voiceState by viewModel.voiceChatState.collectAsStateWithLifecycle()
                            AssistantScreen(
                                uiState = uiState,
                                voiceState = voiceState,
                                onToggleVoiceChat = viewModel::toggleVoiceChat,
                                onStartVoiceListening = viewModel::startVoiceListening,
                                onSetContinuousVoice = viewModel::setVoiceContinuousMode,
                                onClearVoiceChat = viewModel::clearVoiceChat,
                                onTriggerEvent = { event -> viewModel.requestAssistantCommentary(event, isManualPreview = true) },
                                onEvaluateTraffic = viewModel::evaluateTrafficNow,
                                onHumorChange = viewModel::setHumorLevel,
                                onSaveDriverName = viewModel::setDriverName,
                                onSpeakText = viewModel::speakText,
                                onStopSpeaking = viewModel::stopSpeaking
                            )
                        }
                        composable(Routes.PLACES) {
                            PlacesScreen(
                                uiState = uiState,
                                onSaveShortcut = viewModel::saveShortcut
                            )
                        }
                        composable(Routes.CAR_AUTO) {
                            CarAutoScreen(
                                uiState = uiState,
                                onToggleTrip = viewModel::toggleTrip,
                                onResetTrip = viewModel::resetTrip,
                                onGaugeStyleChange = viewModel::setGaugeStyle,
                                onOpenTripsHistory = { navigateTo(Routes.TRIPS) },
                                onOpenPlaces = { navController.navigate(Routes.PLACES) }
                            )
                        }
                        composable(Routes.TRIPS) {
                            TripsScreen(
                                uiState = uiState,
                                showBackButton = false,
                                onBack = { navigateTo(Routes.COCKPIT) },
                                onToggleTrip = viewModel::toggleTrip,
                                onFinishAndSaveTrip = viewModel::finishAndSaveTrip,
                                onRenameTrip = viewModel::renameTrip,
                                onDeleteTrip = viewModel::deleteTrip,
                                onClearAllTrips = viewModel::clearAllTrips
                            )
                        }
                        composable(Routes.SETTINGS) {
                            val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
                            val authScope = androidx.compose.runtime.rememberCoroutineScope()
                            val credentialManager = remember(context) {
                                androidx.credentials.CredentialManager.create(context)
                            }
                            SettingsScreen(
                                uiState = uiState,
                                cloudSyncState = cloudSyncState,
                                onGoogleSignIn = {
                                    viewModel.setCloudSigningIn(true)
                                    com.example.cloud.onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        scope = authScope,
                                        onAuthSuccess = {
                                            viewModel.setCloudSigningIn(false)
                                            Toast.makeText(context, "Google hesabı bağlandı · Yedekleme aktif", Toast.LENGTH_SHORT).show()
                                        },
                                        onAuthError = { msg ->
                                            viewModel.setCloudAuthError(msg)
                                        },
                                        onAuthCancelled = {
                                            viewModel.setCloudSigningIn(false)
                                        }
                                    )
                                },
                                onGoogleSignOut = {
                                    com.example.cloud.signOutGoogleAccount(
                                        credentialManager = credentialManager,
                                        scope = authScope,
                                        onBeforeSignOut = { viewModel.detachCloudListeners() },
                                        onSignOutComplete = {
                                            Toast.makeText(context, "Google hesabından çıkış yapıldı", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                onSyncCloudNow = viewModel::syncCloudNow,
                                onDriverNameChange = viewModel::setDriverName,
                                onAssistantVoiceChange = viewModel::setAssistantVoiceEnabled,
                                onAssistantCommentaryChange = viewModel::setAssistantCommentaryEnabled,
                                onHumorChange = viewModel::setHumorLevel,
                                onSpeedUnitChange = viewModel::setSpeedUnit,
                                onSpeedLimitChange = viewModel::setSpeedLimit,
                                onHapticChange = viewModel::setHapticWarningEnabled,
                                onKeepScreenOnChange = viewModel::setKeepScreenOn,
                                onAutoRecordChange = viewModel::setAutoRecordOnCarConnect,
                                onDayModeChange = viewModel::setDayModeEnabled,
                                onGaugeStyleChange = viewModel::setGaugeStyle,
                                onClusterThemeChange = viewModel::setClusterTheme,
                                onClusterLayoutChange = viewModel::setClusterLayoutMode,
                                onDriveProfileChange = viewModel::applyDriveProfile,
                                onRequestLocationPermission = requestLocationPermissions
                            )
                        }
                    }
                }
            }
        }
    }

    // First-launch Welcome Assistant dialog asking for the driver's name
    if (uiState.settingsLoaded && !uiState.settings.hasSeenWelcomePrompt) {
        WelcomeNameDialog(
            onConfirmName = viewModel::completeWelcomeOnboarding,
            onSkip = viewModel::skipWelcomeOnboarding
        )
    }
}

private fun triggerWarningVibration(context: Context) {
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(180L)
            }
        }
    }
}
