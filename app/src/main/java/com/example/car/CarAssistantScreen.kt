package com.example.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.R
import com.example.ai.CoPilotAiRepository
import com.example.ai.VoiceChatPhase
import com.example.ai.VoiceChatUiState
import com.example.ai.VoiceConversationManager
import com.example.data.AppSettings
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetryRepository
import com.example.data.DrivingEventType
import com.example.data.NavigationHelper
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarAssistantScreen(carContext: CarContext) : Screen(carContext) {

    private val telemetryRepo = DriveTelemetryRepository.getInstance(carContext)
    private val settingsRepo = SettingsRepository.getInstance(carContext)
    private val aiRepo = CoPilotAiRepository.getInstance()
    private val voiceManager = VoiceConversationManager.getInstance(carContext)

    private var settings = AppSettings()
    private var latestMessage: CoPilotMessage? = null
    private var voiceState = VoiceChatUiState()
    private var isLoading = false
    private var screenScope: CoroutineScope? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                scope.launch {
                    settingsRepo.settingsFlow.collectLatest { settings = it }
                }
                scope.launch {
                    telemetryRepo.latestAssistantMessage.collectLatest { msg ->
                        latestMessage = msg
                        invalidate()
                    }
                }
                scope.launch {
                    voiceManager.state.collectLatest { vs ->
                        voiceState = vs
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    private fun triggerVoiceChat() {
        if (!voiceManager.hasAudioPermission()) {
            CarToast.makeText(
                carContext,
                "Mikrofon iznini telefonda Asistan sekmesinden verin.",
                CarToast.LENGTH_LONG
            ).show()
            return
        }
        voiceManager.toggleListening()
        invalidate()
    }

    private fun triggerEvent(type: DrivingEventType) {
        if (isLoading) return
        val scope = screenScope ?: return
        isLoading = true
        invalidate()
        scope.launch {
            try {
                val reply = aiRepo.streamCommentary(
                    eventType = type,
                    driverName = settings.driverName,
                    humorLevel = settings.humorLevel,
                    telemetry = telemetryRepo.telemetry.value,
                    unit = settings.speedUnit,
                    speedLimit = settings.speedLimitValue,
                    isManualPreview = false,
                    onChunk = { }
                )
                val finalReply = reply.ifBlank { "Yola hazırız!" }
                val msg = CoPilotMessage(
                    id = System.currentTimeMillis(),
                    eventType = type,
                    text = finalReply
                )
                telemetryRepo.updateLatestAssistantMessage(msg)
                if (settings.assistantVoiceEnabled) {
                    voiceManager.ttsManager.speak(finalReply)
                }
            } catch (e: Exception) {
                telemetryRepo.updateLatestAssistantMessage(
                    CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = type,
                        text = e.localizedMessage ?: "Asistan yanıt veremedi.",
                        isError = true
                    )
                )
            } finally {
                isLoading = false
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val showLoading = isLoading || voiceState.phase == VoiceChatPhase.THINKING
        val voiceButtonTitle = when (voiceState.phase) {
            VoiceChatPhase.LISTENING -> "Dinliyorum…"
            VoiceChatPhase.SPEAKING -> "Durdur"
            VoiceChatPhase.THINKING -> "Düşünüyor…"
            else -> "Konuş"
        }

        val statusTitle = when (voiceState.phase) {
            VoiceChatPhase.LISTENING -> "Seni dinliyorum…"
            VoiceChatPhase.THINKING -> "Yanıt hazırlanıyor…"
            VoiceChatPhase.SPEAKING -> "Sesli Yanıt"
            VoiceChatPhase.ERROR -> "Sesli Sohbet"
            VoiceChatPhase.IDLE -> latestMessage?.eventType?.titleTr ?: carContext.getString(R.string.car_assistant_title)
        }

        val currentText = when {
            voiceState.phase == VoiceChatPhase.LISTENING && voiceState.heardText.isNotBlank() ->
                "“${voiceState.heardText}”"
            voiceState.phase == VoiceChatPhase.LISTENING ->
                "Doğrudan konuş, Gemini sesli yanıtlayacak."
            voiceState.phase == VoiceChatPhase.ERROR && !voiceState.errorText.isNullOrBlank() ->
                voiceState.errorText!!
            voiceState.lastReply.isNotBlank() ->
                voiceState.lastReply
            latestMessage != null ->
                latestMessage!!.text
            settings.driverName.isNotBlank() ->
                "${settings.driverName}, ‘Konuş’ butonuna dokunup sesli sohbet başlat."
            else ->
                "‘Konuş’ butonuna dokunup sesli sohbet başlat."
        }

        val pane = if (showLoading) {
            Pane.Builder()
                .setLoading(true)
                .build()
        } else {
            val builder = Pane.Builder()
                .addRow(
                    Row.Builder()
                        .setTitle(statusTitle)
                        .addText(currentText)
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle(voiceButtonTitle)
                        .setIcon(
                            CarIcon.Builder(
                                IconCompat.createWithResource(carContext, R.drawable.ic_car_mic)
                            ).build()
                        )
                        .setBackgroundColor(
                            if (voiceState.phase == VoiceChatPhase.LISTENING) CarColor.RED else CarColor.PRIMARY
                        )
                        .setOnClickListener { triggerVoiceChat() }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.car_action_traffic))
                        .setOnClickListener { triggerEvent(DrivingEventType.TRAFFIC_CHECK) }
                        .build()
                )

            if (carContext.carAppApiLevel >= 4) {
                val telemetry = telemetryRepo.telemetry.value
                val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, settings.speedUnit)
                val orbBmp = GaugeBitmapRenderer.renderAssistantCardBitmap(
                    context = carContext,
                    eventType = if (voiceState.phase == VoiceChatPhase.LISTENING || voiceState.phase == VoiceChatPhase.SPEAKING) {
                        DrivingEventType.VOICE_CHAT
                    } else {
                        latestMessage?.eventType
                    },
                    speedInt = speedInt,
                    unitLabel = settings.speedUnit.label,
                    slopePercent = telemetry.slopePercent,
                    gaugeStyle = settings.gaugeStyle
                )
                builder.setImage(
                    CarIcon.Builder(IconCompat.createWithBitmap(orbBmp)).build()
                )
            }

            builder.build()
        }

        return PaneTemplate.Builder(pane)
            .setTitle("Sesli Asistan")
            .setHeaderAction(Action.BACK)
            .build()
    }
}
