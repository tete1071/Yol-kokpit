package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CoPilotAiRepository
import com.example.ai.VoiceAssistantManager
import com.example.data.AppSettings
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetry
import com.example.data.DriveTelemetryRepository
import com.example.data.DrivingEventType
import com.example.data.GaugeStyle
import com.example.data.HumorLevel
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import com.example.data.SpeedUnit
import com.example.data.TrafficEvaluation
import com.example.data.TripHistoryRepository
import com.example.data.db.TripEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"

data class AssistantUiState(
    val isGenerating: Boolean = false,
    val activeEvent: DrivingEventType? = null,
    val streamingText: String = "",
    val latestMessage: CoPilotMessage? = null,
    val errorMessage: String? = null,
    val history: List<CoPilotMessage> = emptyList(),
    val isTrafficLoading: Boolean = false,
    val trafficEvaluation: TrafficEvaluation? = null,
    val trafficError: String? = null,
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
    private val aiRepo = CoPilotAiRepository.getInstance()
    private val voiceConversation = com.example.ai.VoiceConversationManager.getInstance(application)
    private val voiceManager = voiceConversation.ttsManager

    private val hudMode = MutableStateFlow(false)
    private val settingsLoaded = MutableStateFlow(false)
    private val assistantState = MutableStateFlow(AssistantUiState())
    private var commentaryJob: Job? = null
    private var trafficJob: Job? = null
    private var overSpeedLastCommentMs = 0L
    private var autoGreetedThisSession = false
    private var currentSettings = AppSettings()

    val autoSavedNotifications = telemetryRepo.autoSavedNotifications
    val voiceChatState = voiceConversation.state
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
                    if (settings.hasSeenWelcomePrompt && settings.driverName.isNotBlank() && !autoGreetedThisSession) {
                        autoGreetedThisSession = true
                        requestAssistantCommentary(DrivingEventType.WELCOME, isManualPreview = false)
                    }
                } else {
                    cloudSyncManager.scheduleSettingsPush(settings)
                }
            }
        }

        viewModelScope.launch {
            voiceManager.isSpeaking.collect { speaking ->
                assistantState.update { it.copy(isSpeaking = speaking) }
            }
        }

        // Real-time driving event listener (uphill, downhill, hard accel, hard brake, stop-go, cruise)
        viewModelScope.launch {
            telemetryRepo.drivingEvents.collect { event ->
                if (event.isManualPreview || currentSettings.assistantCommentaryEnabled) {
                    requestAssistantCommentary(event.type, isManualPreview = event.isManualPreview)
                }
            }
        }

        // Monitor over-speed transitions for witty safety nudge
        viewModelScope.launch {
            telemetryRepo.telemetry.collect { telemetry ->
                val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, currentSettings.speedUnit)
                if (currentSettings.assistantCommentaryEnabled && speedInt > currentSettings.speedLimitValue) {
                    val now = System.currentTimeMillis()
                    if (now - overSpeedLastCommentMs > 60_000L) {
                        overSpeedLastCommentMs = now
                        requestAssistantCommentary(DrivingEventType.OVER_SPEED, isManualPreview = false)
                    }
                }
            }
        }
    }

    fun requestAssistantCommentary(eventType: DrivingEventType, isManualPreview: Boolean = true) {
        commentaryJob?.cancel()
        commentaryJob = viewModelScope.launch {
            assistantState.update {
                it.copy(
                    isGenerating = true,
                    activeEvent = eventType,
                    streamingText = "",
                    errorMessage = null
                )
            }
            try {
                val reply = aiRepo.streamCommentary(
                    eventType = eventType,
                    driverName = currentSettings.driverName,
                    humorLevel = currentSettings.humorLevel,
                    telemetry = telemetryRepo.telemetry.value,
                    unit = currentSettings.speedUnit,
                    speedLimit = currentSettings.speedLimitValue,
                    isManualPreview = isManualPreview,
                    onChunk = { partial ->
                        assistantState.update { it.copy(streamingText = partial) }
                    }
                )
                if (reply.isNotBlank()) {
                    val msg = CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = eventType,
                        text = reply
                    )
                    telemetryRepo.updateLatestAssistantMessage(msg)
                    assistantState.update { state ->
                        state.copy(
                            isGenerating = false,
                            activeEvent = eventType,
                            streamingText = "",
                            latestMessage = msg,
                            errorMessage = null,
                            history = (listOf(msg) + state.history).take(12)
                        )
                    }
                    if (currentSettings.assistantVoiceEnabled) {
                        voiceManager.speak(reply)
                    }
                } else {
                    assistantState.update {
                        it.copy(
                            isGenerating = false,
                            streamingText = "",
                            errorMessage = "Asistan boş yanıt döndürdü. Tekrar deneyebilirsin."
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant commentary timed out", e)
                assistantState.update {
                    it.copy(
                        isGenerating = false,
                        streamingText = "",
                        errorMessage = "Asistan yanıtı zaman aşımına uğradı. Lütfen tekrar dene."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant commentary failed", e)
                val message = e.localizedMessage ?: "Asistan yanıt veremedi."
                telemetryRepo.updateLatestAssistantMessage(
                    CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = eventType,
                        text = message,
                        isError = true
                    )
                )
                assistantState.update {
                    it.copy(
                        isGenerating = false,
                        streamingText = "",
                        errorMessage = message
                    )
                }
            }
        }
    }

    fun evaluateTrafficNow() {
        if (assistantState.value.isTrafficLoading) return
        trafficJob?.cancel()
        trafficJob = viewModelScope.launch {
            assistantState.update { it.copy(isTrafficLoading = true, trafficError = null) }
            try {
                val evaluation = aiRepo.evaluateTraffic(
                    driverName = currentSettings.driverName,
                    humorLevel = currentSettings.humorLevel,
                    telemetry = telemetryRepo.telemetry.value,
                    unit = currentSettings.speedUnit
                )
                val msg = CoPilotMessage(
                    id = evaluation.timestampMs,
                    eventType = DrivingEventType.TRAFFIC_CHECK,
                    text = "${evaluation.density} (${evaluation.score}/10): ${evaluation.summary}"
                )
                telemetryRepo.updateLatestAssistantMessage(msg)
                assistantState.update { state ->
                    state.copy(
                        isTrafficLoading = false,
                        trafficEvaluation = evaluation,
                        trafficError = null,
                        latestMessage = msg,
                        history = (listOf(msg) + state.history).take(12)
                    )
                }
                if (currentSettings.assistantVoiceEnabled && evaluation.summary.isNotBlank()) {
                    voiceManager.speak("${evaluation.summary} ${evaluation.tip}")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Traffic evaluation timed out", e)
                assistantState.update {
                    it.copy(
                        isTrafficLoading = false,
                        trafficError = "Trafik analizi zaman aşımına uğradı."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Traffic evaluation failed", e)
                assistantState.update {
                    it.copy(
                        isTrafficLoading = false,
                        trafficError = e.localizedMessage ?: "Trafik değerlendirilemedi."
                    )
                }
            }
        }
    }

    fun speakText(text: String) {
        voiceManager.speak(text)
    }

    fun stopSpeaking() {
        voiceManager.stop()
    }

    fun completeWelcomeOnboarding(name: String) {
        viewModelScope.launch {
            settingsRepo.setDriverName(name, markWelcomeSeen = true)
            autoGreetedThisSession = true
            // Trigger personalized greeting right after saving name
            currentSettings = currentSettings.copy(driverName = name.trim(), hasSeenWelcomePrompt = true)
            requestAssistantCommentary(DrivingEventType.WELCOME, isManualPreview = false)
        }
    }

    fun skipWelcomeOnboarding() {
        viewModelScope.launch {
            settingsRepo.markWelcomePromptSeen()
        }
    }

    fun setDriverName(name: String) {
        viewModelScope.launch {
            settingsRepo.setDriverName(name, markWelcomeSeen = true)
        }
    }

    fun setAssistantVoiceEnabled(enabled: Boolean) {
        if (!enabled) voiceManager.stop()
        viewModelScope.launch {
            settingsRepo.setAssistantVoiceEnabled(enabled)
        }
    }

    fun setAssistantCommentaryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAssistantCommentaryEnabled(enabled)
        }
    }

    fun setHumorLevel(level: HumorLevel) {
        viewModelScope.launch {
            settingsRepo.setHumorLevel(level)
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
            val id = telemetryRepo.finishAndSaveTrip(currentSettings.gaugeStyle)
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

    fun toggleVoiceChat() {
        voiceConversation.toggleListening()
    }

    fun startVoiceListening() {
        voiceConversation.startListening()
    }

    fun stopVoiceChat() {
        voiceConversation.stopAll()
    }

    fun setVoiceContinuousMode(enabled: Boolean) {
        voiceConversation.setContinuousMode(enabled)
    }

    fun clearVoiceChat() {
        voiceConversation.clearConversation()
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
        voiceConversation.stopAll()
        telemetryRepo.stopCarConnectionObserver()
        super.onCleared()
    }
}
