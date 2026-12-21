package com.example.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.AppSettings
import com.example.data.CoPilotMessage
import com.example.data.DriveTelemetryRepository
import com.example.data.DrivingEventType
import com.example.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

private const val TAG = "VoiceConversation"

enum class VoiceChatPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

data class VoiceChatUiState(
    val phase: VoiceChatPhase = VoiceChatPhase.IDLE,
    val rmsLevel: Float = 0f,
    val heardText: String = "",
    val lastReply: String = "",
    val errorText: String? = null,
    val continuousMode: Boolean = false
)

/**
 * Shared hands-free Turkish voice-to-voice conversation engine for both the phone app
 * and Android Auto. Uses on-device SpeechRecognizer (tr-TR) -> Firebase AI Logic (Gemini)
 * -> VoiceAssistantManager (Turkish TTS). No typing required.
 */
class VoiceConversationManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val aiRepo = CoPilotAiRepository.getInstance()
    private val telemetryRepo = DriveTelemetryRepository.getInstance(appContext)
    private val settingsRepo = SettingsRepository.getInstance(appContext)
    val ttsManager = VoiceAssistantManager(appContext)

    private var speechRecognizer: SpeechRecognizer? = null
    private var lastSubmittedUtterance: String = ""

    private val _state = MutableStateFlow(VoiceChatUiState())
    val state: StateFlow<VoiceChatUiState> = _state.asStateFlow()

    init {
        scope.launch {
            var wasSpeaking = false
            ttsManager.isSpeaking.collect { speaking ->
                if (speaking) {
                    wasSpeaking = true
                    if (_state.value.phase != VoiceChatPhase.LISTENING) {
                        _state.update { it.copy(phase = VoiceChatPhase.SPEAKING, rmsLevel = 0.65f) }
                    }
                } else if (wasSpeaking) {
                    wasSpeaking = false
                    if (_state.value.phase == VoiceChatPhase.SPEAKING) {
                        val keepGoing = _state.value.continuousMode
                        _state.update { it.copy(phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
                        if (keepGoing && hasAudioPermission()) {
                            delay(450L)
                            if (_state.value.continuousMode && _state.value.phase == VoiceChatPhase.IDLE) {
                                startListening()
                            }
                        }
                    }
                }
            }
        }
    }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun setContinuousMode(enabled: Boolean) {
        _state.update { it.copy(continuousMode = enabled) }
    }

    fun toggleListening() {
        when (_state.value.phase) {
            VoiceChatPhase.LISTENING -> stopListening()
            VoiceChatPhase.SPEAKING -> {
                ttsManager.stop()
                startListening()
            }
            VoiceChatPhase.THINKING -> {
                ttsManager.stop()
                _state.update { it.copy(phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
            }
            else -> startListening()
        }
    }

    fun startListening() {
        if (!hasAudioPermission()) {
            _state.update {
                it.copy(
                    phase = VoiceChatPhase.ERROR,
                    errorText = "Sesli sohbet için mikrofon izni gerekli.",
                    rmsLevel = 0f
                )
            }
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _state.update {
                it.copy(
                    phase = VoiceChatPhase.ERROR,
                    errorText = "Bu cihazda ses tanıma servisi bulunamadı.",
                    rmsLevel = 0f
                )
            }
            return
        }

        // Stop TTS immediately so Gemini never listens to its own reply
        ttsManager.stop()
        lastSubmittedUtterance = ""

        runCatching {
            val recognizer = ensureRecognizer()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }
            _state.update {
                it.copy(
                    phase = VoiceChatPhase.LISTENING,
                    heardText = "",
                    errorText = null,
                    rmsLevel = 0.1f
                )
            }
            recognizer.cancel()
            recognizer.startListening(intent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to start SpeechRecognizer", err)
            _state.update {
                it.copy(
                    phase = VoiceChatPhase.ERROR,
                    errorText = "Mikrofon başlatılamadı.",
                    rmsLevel = 0f
                )
            }
        }
    }

    fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
        if (_state.value.phase == VoiceChatPhase.LISTENING) {
            _state.update { it.copy(phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
        }
    }

    fun stopAll() {
        _state.update { it.copy(continuousMode = false, phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
        runCatching { speechRecognizer?.cancel() }
        ttsManager.stop()
    }

    fun clearConversation() {
        aiRepo.clearVoiceChatHistory()
        _state.update { it.copy(heardText = "", lastReply = "", errorText = null) }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        speechRecognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(appContext).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.update { it.copy(phase = VoiceChatPhase.LISTENING, errorText = null) }
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _state.update { it.copy(rmsLevel = norm) }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _state.update { it.copy(rmsLevel = 0.15f) }
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            // Silence isn't an ugly error — return cleanly to idle
                            _state.update { it.copy(phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
                            return
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni verilmedi."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanıma için internet bağlantısı gerekli."
                        SpeechRecognizer.ERROR_AUDIO -> "Ses kaydı alınamadı."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mikrofon şu an meşgul, tekrar dene."
                        else -> "Ses anlaşılamadı, tekrar dokunup konuş."
                    }
                    _state.update { it.copy(phase = VoiceChatPhase.ERROR, errorText = msg, rmsLevel = 0f) }
                }

                override fun onResults(results: Bundle?) {
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isEmpty()) {
                        _state.update { it.copy(phase = VoiceChatPhase.IDLE, rmsLevel = 0f) }
                        return
                    }
                    if (spoken == lastSubmittedUtterance) return
                    lastSubmittedUtterance = spoken
                    sendToGemini(spoken)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        _state.update { it.copy(heardText = partial) }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            speechRecognizer = sr
        }
    }

    private fun sendToGemini(spoken: String) {
        _state.update {
            it.copy(
                phase = VoiceChatPhase.THINKING,
                heardText = spoken,
                errorText = null,
                rmsLevel = 0.25f
            )
        }
        scope.launch {
            try {
                val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
                val telemetry = telemetryRepo.telemetry.value
                val reply = aiRepo.chatVoiceTurn(
                    userSpeech = spoken,
                    driverName = settings.driverName,
                    humorLevel = settings.humorLevel,
                    telemetry = telemetry,
                    unit = settings.speedUnit,
                    speedLimit = settings.speedLimitValue,
                    onChunk = { partial ->
                        _state.update { it.copy(lastReply = partial) }
                    }
                )
                val finalReply = reply.ifBlank { "Seni duyamadım, bir kez daha söyler misin?" }
                val msg = CoPilotMessage(
                    id = System.currentTimeMillis(),
                    eventType = DrivingEventType.VOICE_CHAT,
                    text = finalReply
                )
                telemetryRepo.updateLatestAssistantMessage(msg)
                _state.update {
                    it.copy(
                        phase = VoiceChatPhase.SPEAKING,
                        lastReply = finalReply,
                        errorText = null
                    )
                }
                ttsManager.speak(finalReply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice chat turn failed", e)
                val errText = e.localizedMessage ?: "Asistan şu an yanıt veremedi."
                telemetryRepo.updateLatestAssistantMessage(
                    CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = DrivingEventType.VOICE_CHAT,
                        text = errText,
                        isError = true
                    )
                )
                _state.update {
                    it.copy(
                        phase = VoiceChatPhase.ERROR,
                        errorText = errText,
                        rmsLevel = 0f
                    )
                }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: VoiceConversationManager? = null

        fun getInstance(context: Context): VoiceConversationManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VoiceConversationManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
