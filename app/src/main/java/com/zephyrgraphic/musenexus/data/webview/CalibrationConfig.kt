package com.zephyrgraphic.musenexus.data.webview

import com.zephyrgraphic.musenexus.ui.groupchat.PromptInjector

/**
 * Editable live calibration profile for Muse.ai DOM selectors, cookie markers,
 * and network stream matching (v2.0).
 *
 * Pure Kotlin (no org.json) so JVM unit tests run cleanly without Android stubs.
 * Users can inspect a live logged-in Muse.ai session in the built-in Live
 * Inspector and update any selector or cookie marker without rebuilding the APK.
 */
data class CalibrationConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val sessionCookieMarkers: List<String> = DEFAULT_SESSION_MARKERS,
    val inputSelector: String = DEFAULT_INPUT_SELECTOR,
    val sendButtonSelector: String = DEFAULT_SEND_BUTTON_SELECTOR,
    val stopButtonSelector: String = DEFAULT_STOP_BUTTON_SELECTOR,
    val messageSelector: String = DEFAULT_MESSAGE_SELECTOR,
    val streamUrlPattern: String = DEFAULT_STREAM_URL_PATTERN,
    val rateLimitKeywords: List<String> = DEFAULT_RATE_LIMIT_KEYWORDS
) {
    fun normalized(): CalibrationConfig = copy(
        baseUrl = baseUrl.trim().ifEmpty { DEFAULT_BASE_URL },
        sessionCookieMarkers = sessionCookieMarkers.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { DEFAULT_SESSION_MARKERS },
        inputSelector = inputSelector.trim().ifEmpty { DEFAULT_INPUT_SELECTOR },
        sendButtonSelector = sendButtonSelector.trim().ifEmpty { DEFAULT_SEND_BUTTON_SELECTOR },
        stopButtonSelector = stopButtonSelector.trim().ifEmpty { DEFAULT_STOP_BUTTON_SELECTOR },
        messageSelector = messageSelector.trim().ifEmpty { DEFAULT_MESSAGE_SELECTOR },
        streamUrlPattern = streamUrlPattern.trim().ifEmpty { DEFAULT_STREAM_URL_PATTERN },
        rateLimitKeywords = rateLimitKeywords.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { DEFAULT_RATE_LIMIT_KEYWORDS }
    )

    fun toJson(): String {
        val c = normalized()
        return buildString {
            append("{")
            append("\"baseUrl\":").append(PromptInjector.quoteJson(c.baseUrl)).append(",")
            append("\"sessionCookieMarkers\":").append(PromptInjector.quoteJson(c.sessionCookieMarkers.joinToString(","))).append(",")
            append("\"inputSelector\":").append(PromptInjector.quoteJson(c.inputSelector)).append(",")
            append("\"sendButtonSelector\":").append(PromptInjector.quoteJson(c.sendButtonSelector)).append(",")
            append("\"stopButtonSelector\":").append(PromptInjector.quoteJson(c.stopButtonSelector)).append(",")
            append("\"messageSelector\":").append(PromptInjector.quoteJson(c.messageSelector)).append(",")
            append("\"streamUrlPattern\":").append(PromptInjector.quoteJson(c.streamUrlPattern)).append(",")
            append("\"rateLimitKeywords\":").append(PromptInjector.quoteJson(c.rateLimitKeywords.joinToString(",")))
            append("}")
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://muse.ai"
        val DEFAULT_SESSION_MARKERS = listOf("session", "__Secure-", "auth")
        const val DEFAULT_INPUT_SELECTOR =
            "textarea, [contenteditable=\"true\"], div[role=\"textbox\"]"
        const val DEFAULT_SEND_BUTTON_SELECTOR =
            "button[aria-label*=\"Send\" i], button[aria-label*=\"Kirim\" i], button[data-testid*=\"send\" i], button[type=\"submit\"]"
        const val DEFAULT_STOP_BUTTON_SELECTOR =
            "button[aria-label*=\"Stop\" i], button[aria-label*=\"Hentikan\" i], button[data-testid*=\"stop\" i]"
        const val DEFAULT_MESSAGE_SELECTOR =
            "[data-testid*=\"message\" i], [class*=\"message\" i], article, main [class*=\"prose\" i]"
        const val DEFAULT_STREAM_URL_PATTERN =
            "(chat|message|completion|stream|agent|muse|api)"
        val DEFAULT_RATE_LIMIT_KEYWORDS = listOf(
            "rate limit",
            "too many requests",
            "quota exceeded",
            "batas tercapai",
            "limit reached"
        )

        fun parseCsv(raw: String): List<String> =
            raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        /**
         * Privacy-safe extraction of cookie NAMES only (never cookie values)
         * for display in the Live Calibration Inspector.
         */
        fun extractCookieNames(rawCookieHeader: String?): List<String> {
            if (rawCookieHeader.isNullOrBlank()) return emptyList()
            return rawCookieHeader.split(";")
                .mapNotNull { part ->
                    val name = part.substringBefore("=", "").trim()
                    name.ifEmpty { null }
                }
                .distinct()
        }

        fun fromJson(raw: String?): CalibrationConfig {
            if (raw.isNullOrBlank()) return CalibrationConfig()
            val map = parseFlatJsonObject(raw)
            return CalibrationConfig(
                baseUrl = map["baseUrl"] ?: DEFAULT_BASE_URL,
                sessionCookieMarkers = map["sessionCookieMarkers"]?.let { parseCsv(it) }
                    ?: DEFAULT_SESSION_MARKERS,
                inputSelector = map["inputSelector"] ?: DEFAULT_INPUT_SELECTOR,
                sendButtonSelector = map["sendButtonSelector"] ?: DEFAULT_SEND_BUTTON_SELECTOR,
                stopButtonSelector = map["stopButtonSelector"] ?: DEFAULT_STOP_BUTTON_SELECTOR,
                messageSelector = map["messageSelector"] ?: DEFAULT_MESSAGE_SELECTOR,
                streamUrlPattern = map["streamUrlPattern"] ?: DEFAULT_STREAM_URL_PATTERN,
                rateLimitKeywords = map["rateLimitKeywords"]?.let { parseCsv(it) }
                    ?: DEFAULT_RATE_LIMIT_KEYWORDS
            ).normalized()
        }

        /** Minimal pure-Kotlin parser for a flat JSON string-to-string object. */
        internal fun parseFlatJsonObject(raw: String): Map<String, String> {
            val result = linkedMapOf<String, String>()
            var i = 0
            val n = raw.length
            fun skipWs() {
                while (i < n && raw[i].isWhitespace()) i++
            }
            fun readJsonString(): String? {
                skipWs()
                if (i >= n || raw[i] != '"') return null
                i++
                val sb = StringBuilder()
                while (i < n) {
                    val c = raw[i++]
                    when {
                        c == '"' -> return sb.toString()
                        c == '\\' && i < n -> {
                            when (val esc = raw[i++]) {
                                '"' -> sb.append('"')
                                '\\' -> sb.append('\\')
                                '/' -> sb.append('/')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'u' -> {
                                    if (i + 4 <= n) {
                                        val code = raw.substring(i, i + 4).toIntOrNull(16)
                                        if (code != null) {
                                            sb.append(code.toChar())
                                            i += 4
                                        }
                                    }
                                }
                                else -> sb.append(esc)
                            }
                        }
                        else -> sb.append(c)
                    }
                }
                return null
            }

            skipWs()
            if (i >= n || raw[i] != '{') return emptyMap()
            i++
            while (i < n) {
                skipWs()
                if (i < n && raw[i] == '}') break
                val key = readJsonString() ?: break
                skipWs()
                if (i >= n || raw[i] != ':') break
                i++
                val value = readJsonString() ?: break
                result[key] = value
                skipWs()
                if (i < n && raw[i] == ',') {
                    i++
                } else {
                    break
                }
            }
            return result
        }
    }
}
