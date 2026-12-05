package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.ui.groupchat.InjectionResult
import com.zephyrgraphic.musenexus.ui.groupchat.PromptInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptInjectorTest {
    @Test
    fun quoteJsonEscapes() {
        assertEquals("\"a\\\"b\\nc\"", PromptInjector.quoteJson("a\"b\nc"))
    }

    @Test
    fun parsesResults() {
        assertEquals(InjectionResult.SENT, PromptInjector.parseResult("\"SENT\""))
        assertEquals(InjectionResult.FILLED_NO_BUTTON, PromptInjector.parseResult("\"FILLED_NO_BUTTON\""))
        assertEquals(InjectionResult.NOT_FOUND, PromptInjector.parseResult("\"NOT_FOUND\""))
        assertEquals(InjectionResult.ERROR, PromptInjector.parseResult("\"ERROR:boom\""))
        assertEquals(InjectionResult.UNKNOWN, PromptInjector.parseResult(null))
    }

    @Test
    fun scriptEscapesPromptSafely() {
        val script = PromptInjector.buildScript("halo \"dunia\"\nbaris kedua")
        assertTrue(script.contains("\\\""))
        assertTrue(script.contains("contenteditable"))
    }
}
