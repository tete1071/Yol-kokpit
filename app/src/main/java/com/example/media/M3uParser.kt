package com.example.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class ParsedM3uEntry(
    val name: String,
    val streamUrl: String,
    val type: MediaChannelType,
    val groupTitle: String,
    val logoUrl: String
)

object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9\-_]+)="([^"]*)"""")

    private val radioKeywords = listOf(
        "radyo", "radio", "fm", "icecast", "shoutcast", "audio", "müzik radyo",
        "streamtheworld", "powerapp", "duhnet", "listen"
    )

    private val radioExtensions = listOf(".mp3", ".aac", ".aacp", ".ogg", ".opus", ".wav", ".flac")

    suspend fun fetchFromUrl(playlistUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = playlistUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext Result.failure(IllegalArgumentException("Geçerli bir http:// veya https:// M3U bağlantısı girin."))
        }
        runCatching {
            var currentUrl = trimmed
            var redirects = 0
            while (redirects < 5) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 18_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "YolKokpit/12.0 IPTV-Player")
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")
                            ?: throw IllegalStateException("Yönlendirme adresi bulunamadı.")
                        currentUrl = URL(URL(currentUrl), loc).toString()
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("M3U indirilemedi (HTTP $code).")
                    }
                    val bytes = conn.inputStream.buffered().use { input ->
                        val maxBytes = 6 * 1024 * 1024 // 6 MB safety cap
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) break
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                    return@runCatching bytes.toString(Charsets.UTF_8)
                } finally {
                    conn.disconnect()
                }
            }
            throw IllegalStateException("Çok fazla yönlendirme yapıldı.")
        }
    }

    fun parse(content: String, maxEntries: Int = 500): List<ParsedM3uEntry> {
        val cleaned = content.removePrefix("\uFEFF")
        val lines = cleaned.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return emptyList()

        val result = ArrayList<ParsedM3uEntry>()
        var pendingName: String? = null
        var pendingGroup = ""
        var pendingLogo = ""
        var pendingRadioAttr = false
        var pendingExtGrp = ""

        for (line in lines) {
            if (result.size >= maxEntries) break
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> continue
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = mutableMapOf<String, String>()
                    attrRegex.findAll(line).forEach { match ->
                        attrs[match.groupValues[1].lowercase(Locale.ROOT)] = match.groupValues[2].trim()
                    }
                    val commaIdx = line.lastIndexOf(',')
                    val titleAfterComma = if (commaIdx in 0 until line.lastIndex) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        ""
                    }
                    pendingName = titleAfterComma.ifBlank { attrs["tvg-name"] ?: attrs["tvg-id"] }
                    pendingGroup = attrs["group-title"].orEmpty().ifBlank { pendingExtGrp }
                    pendingLogo = attrs["tvg-logo"].orEmpty()
                    pendingRadioAttr = attrs["radio"].equals("true", ignoreCase = true)
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingExtGrp = line.substringAfter(':').trim()
                    if (pendingGroup.isBlank()) pendingGroup = pendingExtGrp
                }
                line.startsWith("#") -> continue
                isValidStreamUrl(line) -> {
                    val name = pendingName?.takeIf { it.isNotBlank() } ?: guessNameFromUrl(line)
                    val group = pendingGroup.ifBlank { "M3U Liste" }
                    val type = inferType(
                        name = name,
                        groupTitle = group,
                        url = line,
                        radioFlag = pendingRadioAttr
                    )
                    result.add(
                        ParsedM3uEntry(
                            name = name.take(80),
                            streamUrl = line,
                            type = type,
                            groupTitle = group.take(40),
                            logoUrl = pendingLogo
                        )
                    )
                    pendingName = null
                    pendingGroup = ""
                    pendingLogo = ""
                    pendingRadioAttr = false
                }
            }
        }
        return result
    }

    fun isValidStreamUrl(value: String): Boolean {
        val lower = value.lowercase(Locale.ROOT)
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("rtmp://")
    }

    private fun inferType(
        name: String,
        groupTitle: String,
        url: String,
        radioFlag: Boolean
    ): MediaChannelType {
        if (radioFlag) return MediaChannelType.RADIO
        val lowerUrl = url.lowercase(Locale.ROOT)
        val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
        if (radioExtensions.any { cleanPath.endsWith(it) }) {
            return MediaChannelType.RADIO
        }
        if (cleanPath.endsWith(".m3u8") || cleanPath.endsWith(".mpd") || cleanPath.endsWith(".ts")) {
            val lowerGroup = groupTitle.lowercase(Locale.ROOT)
            return if (lowerGroup.contains("radyo") || lowerGroup.contains("radio")) {
                MediaChannelType.RADIO
            } else {
                MediaChannelType.TV
            }
        }
        val combined = "${name.lowercase(Locale.ROOT)} ${groupTitle.lowercase(Locale.ROOT)} $lowerUrl"
        return if (radioKeywords.any { combined.contains(it) }) {
            MediaChannelType.RADIO
        } else {
            MediaChannelType.TV
        }
    }

    private fun guessNameFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val last = clean.substringAfterLast('/')
            .removeSuffix(".m3u8")
            .removeSuffix(".mp3")
            .removeSuffix(".aac")
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
        return last.ifBlank { "Yayın Kanalı" }
    }
}
