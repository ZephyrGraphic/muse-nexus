package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseJsScriptsTest {

    @Test
    fun parsesSendStatusVariants() {
        assertEquals(MuseJsScripts.SendStatus.SENT, MuseJsScripts.parseSendStatus("\"SENT\""))
        assertEquals(MuseJsScripts.SendStatus.SENT_ENTER, MuseJsScripts.parseSendStatus("\"SENT_ENTER\""))
        assertEquals(MuseJsScripts.SendStatus.NOT_FOUND, MuseJsScripts.parseSendStatus("\"NOT_FOUND\""))
        assertEquals(MuseJsScripts.SendStatus.ERROR, MuseJsScripts.parseSendStatus("\"ERROR:boom\""))
        assertEquals(MuseJsScripts.SendStatus.UNKNOWN, MuseJsScripts.parseSendStatus("null"))
    }

    @Test
    fun parsesExtractStateWithNewlinesAndQuotes() {
        val raw = "\"1|||MN_F|||4|||MN_F|||0|||MN_F|||Baris 1\\n\\\"Kutipan\\\"\""
        val parsed = MuseJsScripts.parseExtractState(raw)
        assertNotNull(parsed)
        assertTrue(parsed!!.isStreaming)
        assertEquals(4, parsed.messageCount)
        assertEquals("Baris 1\n\"Kutipan\"", parsed.text)
    }

    @Test
    fun parsesInspectorProbePayload() {
        val raw = "\"https://muse.ai/c/123|||MN_F|||textarea#prompt|||MN_F|||button.send|||MN_I|||button.stop|||MN_F|||article.msg|||MN_F|||FETCH /api/chat\""
        val probe = MuseJsScripts.parseInspectorProbe(raw)
        assertNotNull(probe)
        assertEquals("https://muse.ai/c/123", probe!!.pageUrl)
        assertEquals(listOf("textarea#prompt"), probe.inputs)
        assertEquals(listOf("button.send", "button.stop"), probe.buttons)
        assertEquals(listOf("article.msg"), probe.messages)
        assertEquals(listOf("FETCH /api/chat"), probe.networkUrls)
        assertNull(MuseJsScripts.parseInspectorProbe("null"))
    }

    @Test
    fun scriptsIncludeCalibratedSelectorsSafely() {
        val cfg = CalibrationConfig(inputSelector = "textarea[name=\"q\"]")
        val script = MuseJsScripts.buildSendPromptScript("Halo \"Aa\"\nBaris 2", cfg)
        assertTrue(script.contains("\\\"q\\\""))
        assertTrue(script.contains("\\nBaris 2"))
    }
}
