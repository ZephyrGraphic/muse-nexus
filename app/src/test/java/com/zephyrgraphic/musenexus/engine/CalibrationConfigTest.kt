package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import com.zephyrgraphic.musenexus.data.webview.SessionCookieChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationConfigTest {

    @Test
    fun jsonRoundTripPreservesCustomSelectorsAndMarkers() {
        val original = CalibrationConfig(
            baseUrl = "https://muse.ai/chat",
            sessionCookieMarkers = listOf("muse_sid", "__Secure-muse"),
            inputSelector = "div[contenteditable=\"true\"][data-role=\"prompt\"]",
            sendButtonSelector = "button[data-testid=\"send-btn\"]",
            stopButtonSelector = "button[data-testid=\"stop-btn\"]",
            messageSelector = "[data-role=\"assistant\"]",
            streamUrlPattern = "(api/v2/chat|sse)",
            rateLimitKeywords = listOf("quota full", "too fast")
        )
        val encoded = original.toJson()
        val decoded = CalibrationConfig.fromJson(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun blankOrMalformedJsonFallsBackToDefaults() {
        val defaults = CalibrationConfig()
        assertEquals(defaults, CalibrationConfig.fromJson(null))
        assertEquals(defaults, CalibrationConfig.fromJson(""))
        assertEquals(defaults, CalibrationConfig.fromJson("{broken"))
    }

    @Test
    fun extractCookieNamesNeverIncludesValues() {
        val names = CalibrationConfig.extractCookieNames(
            "muse_sid=super_secret_token_123; theme=dark; __Secure-auth=xyz999; muse_sid=dup"
        )
        assertEquals(listOf("muse_sid", "theme", "__Secure-auth"), names)
        assertFalse(names.any { it.contains("super_secret") || it.contains("xyz999") })
    }

    @Test
    fun customCookieMarkersWorkInSessionCookieChecker() {
        val raw = "muse_sid=abc; theme=dark"
        assertFalse(SessionCookieChecker.containsSessionMarker(raw))
        assertTrue(SessionCookieChecker.containsSessionMarker(raw, listOf("muse_sid")))
    }
}
