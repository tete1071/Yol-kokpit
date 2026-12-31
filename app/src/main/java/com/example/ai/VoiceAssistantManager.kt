package com.example.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceAssistant"

class VoiceAssistantManager(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pendingParts: List<String> = emptyList()
    private var pendingPauseMs: Long = DEFAULT_PART_PAUSE_MS
    private var lastUtteranceId: String? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext, this)
        }.onFailure {
            Log.e(TAG, "Failed to initialize TextToSpeech", it)
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS init returned status $status")
            return
        }
        val engine = tts ?: return
        val turkish = Locale("tr", "TR")
        val langResult = engine.setLanguage(turkish)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "Turkish TTS voice not installed; falling back to default locale")
        }
        engine.setSpeechRate(1.03f)
        engine.setPitch(1.0f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == null || utteranceId == lastUtteranceId) {
                    _isSpeaking.value = false
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == null || utteranceId == lastUtteranceId) {
                    _isSpeaking.value = false
                }
            }
        })
        isReady = true
        if (pendingParts.isNotEmpty()) {
            val queued = pendingParts
            val pause = pendingPauseMs
            pendingParts = emptyList()
            speakParts(queued, pause)
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        speakParts(listOf(clean), pauseMs = 0L)
    }

    /**
     * Speaks each non-blank part as a separate utterance with a short natural pause
     * between them (e.g. salutation first, then welcome message, then weather).
     */
    fun speakParts(parts: List<String>, pauseMs: Long = DEFAULT_PART_PAUSE_MS) {
        val cleaned = parts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return
        if (!isReady) {
            pendingParts = cleaned
            pendingPauseMs = pauseMs
            return
        }
        val engine = tts ?: return
        runCatching {
            cleaned.forEachIndexed { index, part ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (index > 0 && pauseMs > 0L) {
                    engine.playSilentUtterance(pauseMs, TextToSpeech.QUEUE_ADD, "pause_${UUID.randomUUID()}")
                }
                val utteranceId = UUID.randomUUID().toString()
                if (index == cleaned.lastIndex) {
                    lastUtteranceId = utteranceId
                }
                engine.speak(part, queueMode, null, utteranceId)
            }
        }.onFailure {
            Log.e(TAG, "Failed to speak utterance sequence", it)
            _isSpeaking.value = false
        }
    }

    fun stop() {
        pendingParts = emptyList()
        lastUtteranceId = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun shutdown() {
        pendingParts = emptyList()
        lastUtteranceId = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
        _isSpeaking.value = false
    }

    companion object {
        const val DEFAULT_PART_PAUSE_MS = 420L
    }
}
