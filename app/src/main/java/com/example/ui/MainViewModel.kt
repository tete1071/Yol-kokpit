package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.DriveAnnouncer
import com.example.data.AppSettings
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.DrivingEventType
import com.example.data.GaugeStyle
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.SpeedUnit
import com.example.data.TripHistoryRepository
import com.example.data.db.TripEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssistantUiState(
    val activeEvent: DrivingEventType? = null,
    val latestMessage: CoPilotMessage? = null,
    val isSpeaking: Boolean = false
)

data class MainUiState(
    val telemetry: DriveTelemetry = DriveTelemetry(),
    val settings: AppSettings = AppSettings(),
    val hudModeEnabled: Boolean = false,
    val settingsLoaded: Boolean = false,
    val assistant: AssistantUiState = AssistantUiState(),
    val tripsHistory: List<TripEntity> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(application)
    private val settingsRepo = SettingsRepository.getInstance(application)
    private val tripHistoryRepo = TripHistoryRepository.getInstance(application)
    private val cloudSyncManager = com.example.cloud.CloudSyncManager.getInstance(application)
    private val announcer = DriveAnnouncer.getInstance(application)

    private val hudMode = MutableStateFlow(false)
    private val settingsLoaded = MutableStateFlow(false)
    private val assistantState = MutableStateFlow(AssistantUiState())
    private var overSpeedLastAnnounceMs = 0L
    private var breakReminderAnnouncedForTrip = false
    private var autoGreetedThisSession = false
    private var currentSettings = AppSettings()

    val autoSavedNotifications = telemetryRepo.autoSavedNotifications
    val cloudSyncState = cloudSyncManager.syncState

    val uiState: StateFlow<MainUiState> = combine(
        telemetryRepo.telemetry,
        settingsRepo.settingsFlow,
        hudMode,
        settingsLoaded,
        assistantState,
        tripHistoryRepo.allTrips
    ) { args ->
        val telemetry = args[0] as DriveTelemetry
        val settings = args[1] as AppSettings
        val hud = args[2] as Boolean
        val loaded = args[3] as Boolean
        val assistant = args[4] as AssistantUiState
        @Suppress("UNCHECKED_CAST")
        val trips = args[5] as List<TripEntity>
        MainUiState(
            telemetry = telemetry,
            settings = settings,
            hudModeEnabled = hud,
            settingsLoaded = loaded,
            assistant = assistant,
            tripsHistory = trips
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = MainUiState()
    )

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { settings ->
                currentSettings = settings
                if (!settingsLoaded.value) {
                    settingsLoaded.value = true
                    if (settings.hasSeenWelcomePrompt && !autoGreetedThisSession) {
                        autoGreetedThisSession = true
                        if (announcer.shouldAnnounceWelcome()) {
                            publishAnnouncement(DrivingEventType.WELCOME)
                        }
                    }
                } else {
                    cloudSyncManager.scheduleSettingsPush(settings)
                }
            }
        }

        // Keep UI announcement banner synchronized with background car connect/disconnect messages
        viewModelScope.launch {
            telemetryRepo.latestAssistantMessage.collect { msg ->
                if (msg != null) {
                    assistantState.update {
                        it.copy(
                            activeEvent = msg.eventType,
                            latestMessage = msg
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            announcer.isSpeaking.collect { speaking ->
                assistantState.update { it.copy(isSpeaking = speaking) }
            }
        }

        // Real-time road & car event alerts (uphill, downhill, hard accel, hard brake, stop-go, cruising)
        viewModelScope.launch {
            telemetryRepo.drivingEvents.collect { event ->
                if (event.isManualPreview || currentSettings.assistantCommentaryEnabled) {
                    publishAnnouncement(event.type)
                }
            }
        }

        // Monitor over-speed, weather alerts, and 90-min break reminder locally
        viewModelScope.launch {
            telemetryRepo.telemetry.collect { telemetry ->
                if (telemetry.elapsedSeconds == 0L) {
                    breakReminderAnnouncedForTrip = false
                }
                if (!currentSettings.assistantCommentaryEnabled) return@collect

                val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, currentSettings.speedUnit)
                if (speedInt > currentSettings.speedLimitValue) {
                    val now = System.currentTimeMillis()
                    if (now - overSpeedLastAnnounceMs > 60_000L) {
                        overSpeedLastAnnounceMs = now
                        publishAnnouncement(DrivingEventType.OVER_SPEED)
                    }
                }

                if (telemetry.breakReminderActive && !breakReminderAnnouncedForTrip) {
                    breakReminderAnnouncedForTrip = true
                    publishAnnouncement(DrivingEventType.BREAK_REMINDER)
                }

                val weatherAlert = announcer.checkWeatherAlert(telemetry.weather)
                if (weatherAlert != null) {
                    publishTextAnnouncement(DrivingEventType.WEATHER_ALERT, weatherAlert)
                }
            }
        }
    }

    private fun publishAnnouncement(eventType: DrivingEventType) {
        if (eventType == DrivingEventType.WELCOME) {
            val parts = announcer.buildWelcomeParts(
                driverName = currentSettings.driverName,
                customMessage = currentSettings.welcomeMessage,
                weather = telemetryRepo.telemetry.value.weather,
                includeWeather = currentSettings.welcomeIncludeWeather
            )
            publishPartsAnnouncement(DrivingEventType.WELCOME, parts)
            return
        }
        val text = announcer.buildEventMessage(
            type = eventType,
            driverName = currentSettings.driverName,
            telemetry = telemetryRepo.telemetry.value,
            unit = currentSettings.speedUnit,
            speedLimit = currentSettings.speedLimitValue,
            welcomeMessage = currentSettings.welcomeMessage,
            welcomeIncludeWeather = currentSettings.welcomeIncludeWeather
        )
        publishTextAnnouncement(eventType, text)
    }

    private fun publishPartsAnnouncement(eventType: DrivingEventType, parts: List<String>) {
        val combined = parts.joinToString(" ").trim()
        if (combined.isBlank()) return
        val msg = CoPilotMessage(
            id = System.currentTimeMillis(),
            eventType = eventType,
            text = combined
        )
        telemetryRepo.updateLatestAssistantMessage(msg)
        assistantState.update {
            it.copy(
                activeEvent = eventType,
                latestMessage = msg
            )
        }
        announcer.speakPartsIfEnabled(parts, currentSettings.assistantVoiceEnabled)
    }

    private fun publishTextAnnouncement(eventType: DrivingEventType, text: String) {
        if (text.isBlank()) return
        val msg = CoPilotMessage(
            id = System.currentTimeMillis(),
            eventType = eventType,
            text = text
        )
        telemetryRepo.updateLatestAssistantMessage(msg)
        assistantState.update {
            it.copy(
                activeEvent = eventType,
                latestMessage = msg
            )
        }
        announcer.speakIfEnabled(text, currentSettings.assistantVoiceEnabled)
    }

    fun speakText(text: String) {
        announcer.speak(text)
    }

    fun previewWelcomeMessage(
        driverName: String = currentSettings.driverName,
        customMessage: String = currentSettings.welcomeMessage,
        includeWeather: Boolean = currentSettings.welcomeIncludeWeather
    ) {
        val parts = announcer.buildWelcomeParts(
            driverName = driverName,
            customMessage = customMessage,
            weather = telemetryRepo.telemetry.value.weather,
            includeWeather = includeWeather
        )
        announcer.speakParts(parts)
    }

    fun stopSpeaking() {
        announcer.stop()
    }

    fun completeWelcomeOnboarding(name: String) {
        viewModelScope.launch {
            settingsRepo.setDriverName(name, markWelcomeSeen = true)
            autoGreetedThisSession = true
            currentSettings = currentSettings.copy(driverName = name.trim(), hasSeenWelcomePrompt = true)
            announcer.markWelcomeAnnounced()
            publishAnnouncement(DrivingEventType.WELCOME)
        }
    }

    fun skipWelcomeOnboarding() {
        viewModelScope.launch {
            settingsRepo.markWelcomePromptSeen()
            autoGreetedThisSession = true
            announcer.markWelcomeAnnounced()
            publishAnnouncement(DrivingEventType.WELCOME)
        }
    }

    fun setDriverName(name: String) {
        viewModelScope.launch {
            settingsRepo.setDriverName(name, markWelcomeSeen = true)
        }
    }

    fun setWelcomeMessage(message: String) {
        viewModelScope.launch {
            settingsRepo.setWelcomeMessage(message)
        }
    }

    fun setWelcomeIncludeWeather(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setWelcomeIncludeWeather(enabled)
        }
    }

    fun setAssistantVoiceEnabled(enabled: Boolean) {
        if (!enabled) announcer.stop()
        viewModelScope.launch {
            settingsRepo.setAssistantVoiceEnabled(enabled)
        }
    }

    fun setAssistantCommentaryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAssistantCommentaryEnabled(enabled)
        }
    }

    fun startTracking() {
        telemetryRepo.startTracking()
    }

    fun stopTracking() {
        telemetryRepo.stopTracking()
    }

    fun toggleTrip() {
        telemetryRepo.startOrToggleTrip()
    }

    fun finishAndSaveTrip(onResult: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val snap = telemetryRepo.telemetry.value
            val id = telemetryRepo.finishAndSaveTrip(currentSettings.gaugeStyle)
            if (id != null) {
                val farewell = announcer.buildFarewellMessage(
                    driverName = currentSettings.driverName,
                    distanceMeters = snap.distanceMeters,
                    elapsedSeconds = snap.elapsedSeconds,
                    unit = currentSettings.speedUnit
                )
                publishTextAnnouncement(DrivingEventType.FAREWELL, farewell)
            }
            onResult(id)
        }
    }

    fun renameTrip(id: Long, title: String) {
        viewModelScope.launch {
            tripHistoryRepo.renameTrip(id, title)
        }
    }

    fun deleteTrip(id: Long) {
        viewModelScope.launch {
            tripHistoryRepo.deleteTrip(id)
        }
    }

    fun clearAllTrips() {
        viewModelScope.launch {
            tripHistoryRepo.clearAllTrips()
        }
    }

    fun setGaugeStyle(style: GaugeStyle) {
        viewModelScope.launch {
            settingsRepo.setGaugeStyle(style)
        }
    }

    fun setClusterTheme(theme: com.example.data.ClusterTheme) {
        viewModelScope.launch {
            settingsRepo.setClusterTheme(theme)
        }
    }

    fun setClusterLayoutMode(mode: com.example.data.ClusterLayoutMode) {
        viewModelScope.launch {
            settingsRepo.setClusterLayoutMode(mode)
        }
    }

    fun applyDriveProfile(profile: com.example.data.DriveProfile) {
        viewModelScope.launch {
            settingsRepo.applyDriveProfile(profile)
        }
    }

    fun resetZeroToHundred() {
        telemetryRepo.resetZeroToHundred()
    }

    fun resetTrip() {
        telemetryRepo.resetTrip()
    }

    fun toggleHudMode() {
        hudMode.value = !hudMode.value
    }

    fun exitHudMode() {
        hudMode.value = false
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        viewModelScope.launch {
            settingsRepo.setSpeedUnit(unit)
        }
    }

    fun setSpeedLimit(limit: Int) {
        viewModelScope.launch {
            settingsRepo.setSpeedLimit(limit)
        }
    }

    fun setHapticWarningEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setHapticWarningEnabled(enabled)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setKeepScreenOn(enabled)
        }
    }

    fun setAutoRecordOnCarConnect(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoRecordOnCarConnect(enabled)
        }
    }

    fun setDayModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setDayModeEnabled(enabled)
        }
    }

    fun saveShortcut(id: String, label: String, address: String) {
        viewModelScope.launch {
            settingsRepo.saveShortcut(id, label, address)
        }
    }

    fun syncCloudNow() {
        cloudSyncManager.syncNow()
    }

    fun setCloudSigningIn(active: Boolean) {
        cloudSyncManager.setSigningIn(active)
    }

    fun setCloudAuthError(message: String) {
        cloudSyncManager.setAuthError(message)
    }

    suspend fun detachCloudListeners() {
        cloudSyncManager.detachListeners()
    }

    fun hasLocationPermission(): Boolean = telemetryRepo.hasLocationPermission()

    override fun onCleared() {
        announcer.stop()
        telemetryRepo.stopCarConnectionObserver()
        super.onCleared()
    }
}
