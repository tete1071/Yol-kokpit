package com.example.ai

import android.util.Log
import com.example.data.DriveTelemetry
import com.example.data.DrivingEventType
import com.example.data.HumorLevel
import com.example.data.NavigationHelper
import com.example.data.SpeedUnit
import com.example.data.TrafficEvaluation
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Calendar

private const val TAG = "CoPilotAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SYSTEM_PROMPT = """
Sen YolKokpit adlı Android Auto sürüş uygulamasının Türkçe konuşan, zeki, sıcakkanlı ve esprili yol asistanısın.
Kurallar:
- Yanıtların DAİMA doğal ve günlük Türkçe olsun.
- Sürücünün adı verilmişse mutlaka adıyla samimi şekilde hitap et (ör. "Hakan", "Zeynep").
- Yorumlarını sürücüyü yoldan koparmamak için kısa tut: en fazla 1-2 cümle (sesli okunmaya uygun, emojisiz, yıldız/markdown kullanmadan).
- Güvenliği teşvik et: hız aşımı veya sert frende şakacı ama yapıcı uyar.
- Asla göremediğin kesin sokak/kaza bilgisi uydurma; trafik yorumlarını yalnızca verilen hız, dur-kalk sıklığı, gün/saat ve konum bağlamına dayandır.
""".trimIndent()

private val TRAFFIC_SCHEMA = Schema.obj(
    properties = mapOf(
        "density" to Schema.enumeration(
            values = listOf("Akıcı", "Orta", "Yoğun", "Dur-Kalk"),
            description = "Mevcut telemetri ve saat bağlamına göre tahmini trafik yoğunluğu"
        ),
        "score" to Schema.integer(
            description = "1 (kilitli trafik) ile 10 (tertemiz akıcı yol) arası sürüş akıcılık puanı"
        ),
        "summary" to Schema.string(
            description = "Sürücüye adıyla hitap eden kısa (1-2 cümle) esprili trafik değerlendirmesi, emojisiz"
        ),
        "tip" to Schema.string(
            description = "Kısa ve pratik sürüş veya mola önerisi, 1 cümle, emojisiz"
        )
    )
)

class CoPilotAiRepository {

    private fun createCommentaryModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(SYSTEM_PROMPT) },
            generationConfig = generationConfig {
                temperature = 0.9f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createTrafficModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(SYSTEM_PROMPT) },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = TRAFFIC_SCHEMA
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCommentModel by lazy {
        createCommentaryModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackCommentModel by lazy {
        createCommentaryModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val primaryTrafficModel by lazy {
        createTrafficModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackTrafficModel by lazy {
        createTrafficModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamCommentary(
        eventType: DrivingEventType,
        driverName: String,
        humorLevel: HumorLevel,
        telemetry: DriveTelemetry,
        unit: SpeedUnit,
        speedLimit: Int,
        isManualPreview: Boolean,
        onChunk: (String) -> Unit
    ): String {
        val prompt = buildCommentaryPrompt(
            eventType = eventType,
            driverName = driverName,
            humorLevel = humorLevel,
            telemetry = telemetry,
            unit = unit,
            speedLimit = speedLimit,
            isManualPreview = isManualPreview
        )
        return runWithFallback(primaryCommentModel, fallbackCommentModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }

    private val voiceChatHistory = mutableListOf<com.google.firebase.ai.type.Content>()

    fun clearVoiceChatHistory() {
        voiceChatHistory.clear()
    }

    /**
     * Multi-turn voice-to-voice chat turn powered by Firebase AI Logic.
     * Injects live telemetry context (speed, slope, distance, duration, weather, score)
     * and returns a short, natural Turkish reply ready for Text-to-Speech.
     */
    suspend fun chatVoiceTurn(
        userSpeech: String,
        driverName: String,
        humorLevel: HumorLevel,
        telemetry: DriveTelemetry,
        unit: SpeedUnit,
        speedLimit: Int,
        onChunk: (String) -> Unit = {}
    ): String {
        val cleanSpeech = userSpeech.trim()
        if (cleanSpeech.isEmpty()) return ""

        val cal = Calendar.getInstance()
        val timeStr = String.format(java.util.Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        val dayName = turkishDayOfWeek(cal.get(Calendar.DAY_OF_WEEK))
        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val distStr = NavigationHelper.formatDistance(telemetry.distanceMeters, unit)
        val durStr = NavigationHelper.formatDurationMinutesTr(telemetry.elapsedSeconds)
        val weatherInfo = telemetry.weather?.shortLabel() ?: "bilinmiyor"
        val nameInfo = driverName.trim().ifBlank { "Sürücü" }

        val contextualTurn = """
        [Canlı araç bağlamı: Sürücü=$nameInfo, Üslup=${humorLevel.displayName}, Gün=$dayName $timeStr, Hız=$speedInt ${unit.label} (Limit $speedLimit), Eğim=${String.format(java.util.Locale.US, "%+.1f%%", telemetry.slopePercent)}, Mesafe=$distStr, Süre=$durStr, Skor=${telemetry.drivingScore}/100, Hava=$weatherInfo]
        Sürücü sesli olarak şunu söyledi: "$cleanSpeech"
        Doğal, samimi ve sesli okunmaya uygun kısa Türkçe yanıt ver (en fazla 1-3 cümle, emojisiz, yıldız/markdown kullanmadan).
        """.trimIndent()

        val historySnapshot = voiceChatHistory.takeLast(10)
        val replyText = runWithFallback(primaryCommentModel, fallbackCommentModel) { model ->
            val chat = model.startChat(history = historySnapshot)
            val accumulated = StringBuilder()
            chat.sendMessageStream(contextualTurn).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }

        if (replyText.isNotBlank()) {
            voiceChatHistory.add(content("user") { text(cleanSpeech) })
            voiceChatHistory.add(content("model") { text(replyText) })
            while (voiceChatHistory.size > 12) {
                voiceChatHistory.removeAt(0)
            }
        }
        return replyText
    }

    suspend fun evaluateTraffic(
        driverName: String,
        humorLevel: HumorLevel,
        telemetry: DriveTelemetry,
        unit: SpeedUnit
    ): TrafficEvaluation {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val dayName = turkishDayOfWeek(cal.get(Calendar.DAY_OF_WEEK))
        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val avgInt = (telemetry.averageSpeedMps * unit.factorFromMps).toInt()
        val nameInfo = driverName.trim().ifBlank { "Sürücü" }

        val prompt = """
        Sürücü adı: $nameInfo
        Üslup: ${humorLevel.promptDescription}
        Zaman: $dayName, ${String.format("%02d:%02d", hour, minute)}
        Anlık hız: $speedInt ${unit.label}
        Yolculuk ortalama hızı: $avgInt ${unit.label}
        Son pencerede dur-kalk sayısı: ${telemetry.recentStopGoCount}
        Eğim: ${String.format("%.1f", telemetry.slopePercent)}%
        GPS koordinatı: ${telemetry.latitude?.let { String.format("%.3f", it) } ?: "bilinmiyor"}, ${telemetry.longitude?.let { String.format("%.3f", it) } ?: "bilinmiyor"}
        GPS durumu: ${telemetry.gpsStatus.name}

        Bu verilere ve günün saatine göre anlık trafiği esprili ve gerçekçi biçimde değerlendir.
        Eğer GPS hızı 0 veya konum bilinmiyorsa bunu nazikçe hesaba katarak gün/saat ve sürüş başlangıcı bağlamında değerlendirme yap, uydurma kaza/sokak bilgisi verme.
        """.trimIndent()

        val rawJson = runWithFallback(primaryTrafficModel, fallbackTrafficModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Asistan boş trafik yanıtı döndürdü.")
        }

        val json = JSONObject(rawJson)
        return TrafficEvaluation(
            density = json.optString("density", "Orta"),
            score = json.optInt("score", 6).coerceIn(1, 10),
            summary = json.optString("summary", "").trim(),
            tip = json.optString("tip", "").trim(),
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun buildCommentaryPrompt(
        eventType: DrivingEventType,
        driverName: String,
        humorLevel: HumorLevel,
        telemetry: DriveTelemetry,
        unit: SpeedUnit,
        speedLimit: Int,
        isManualPreview: Boolean
    ): String {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val greetingPeriod = when (hour) {
            in 5..11 -> "sabah"
            in 12..17 -> "öğle/ikindi"
            in 18..22 -> "akşam"
            else -> "gece"
        }
        val speedInt = NavigationHelper.formatSpeedInt(telemetry.currentSpeedMps, unit)
        val nameInfo = driverName.trim().ifBlank { "Sürücü" }
        val scenarioLabel = when (eventType) {
            DrivingEventType.WELCOME -> "Sürücü araca bindi ve uygulamayı açtı. Onu günün $greetingPeriod saatine uygun, sıcak ve esprili biçimde karşıla."
            DrivingEventType.UPHILL_CLIMB -> "Araç şu an yokuş yukarı çıkıyor (eğim: %${String.format("%.1f", telemetry.slopePercent.takeIf { it > 1f } ?: 7.2f)}). Yokuş çıkışı hakkında esprili bir yorum yap."
            DrivingEventType.DOWNHILL_DESCENT -> "Araç şu an yokuş aşağı iniyor (eğim: %${String.format("%.1f", telemetry.slopePercent.takeIf { it < -1f } ?: -6.5f)}). Motor freni ve keyifli iniş hakkında esprili bir yorum yap."
            DrivingEventType.HARD_ACCELERATION -> "Sürücü aniden gaza bastı ve sert hızlandı! İvme: ${String.format("%.1f", telemetry.accelerationMps2.takeIf { it > 1.5f } ?: 3.2f)} m/s². Esprili ama güvenli sürüşü hatırlatan bir tepki ver."
            DrivingEventType.HARD_BRAKING -> "Sürücü ani fren yaptı! Yavaşlama: ${String.format("%.1f", telemetry.accelerationMps2.takeIf { it < -1.5f } ?: -3.8f)} m/s². Komik ve takip mesafesini hatırlatan bir tepki ver."
            DrivingEventType.OVER_SPEED -> "Sürücü hız sınırını (${speedLimit} ${unit.label}) aştı. Esprili ama sakinleşmeye davet eden kısa bir uyarı yap."
            DrivingEventType.STOP_AND_GO_TRAFFIC -> "Araç dur-kalk yoğun trafikte ilerliyor (son pencerede ${telemetry.recentStopGoCount.coerceAtLeast(3)} dur-kalk). Sürücüye sabır ve mizah dolu bir yorum yap."
            DrivingEventType.CRUISING -> "Araç sabit ve akıcı hızda seyrediyor. Keyifli ve tebrik eden esprili bir yorum yap."
            DrivingEventType.TRAFFIC_CHECK -> "Sürücü anlık trafik durumunu sordu. Günün $greetingPeriod saatine ve hızına göre kısa, esprili bir değerlendirme yap."
            DrivingEventType.VOICE_CHAT -> "Sürücü sesli sohbet başlattı. Kısa, sıcak ve neşeli bir selamla sohbete davet et."
        }
        val modeNote = if (isManualPreview) {
            "Not: Sürücü bu yorumu test etmek için manuel tetikledi; senaryonun içindeymiş gibi doğal tepki ver."
        } else {
            "Not: Bu olay az önce araç sensörleri tarafından gerçek zamanlı algılandı."
        }

        return """
        Sürücü adı: $nameInfo
        Üslup: ${humorLevel.promptDescription}
        Zaman dilimi: $greetingPeriod (${String.format("%02d:%02d", hour, cal.get(Calendar.MINUTE))})
        Güncel hız: $speedInt ${unit.label} (Limit: $speedLimit ${unit.label})
        Durum: $scenarioLabel
        $modeNote

        Kısa (en fazla 1-2 cümle), esprili ve sesli okunmaya uygun Türkçe yanıt ver. Emojiler ve markdown kullanma.
        """.trimIndent()
    }

    private fun turkishDayOfWeek(day: Int): String = when (day) {
        Calendar.MONDAY -> "Pazartesi"
        Calendar.TUESDAY -> "Salı"
        Calendar.WEDNESDAY -> "Çarşamba"
        Calendar.THURSDAY -> "Perşembe"
        Calendar.FRIDAY -> "Cuma"
        Calendar.SATURDAY -> "Cumartesi"
        else -> "Pazar"
    }

    companion object {
        @Volatile
        private var INSTANCE: CoPilotAiRepository? = null

        fun getInstance(): CoPilotAiRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CoPilotAiRepository().also { INSTANCE = it }
            }
        }
    }
}
