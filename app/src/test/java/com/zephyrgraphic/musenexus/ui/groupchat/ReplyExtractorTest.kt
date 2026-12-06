package com.zephyrgraphic.musenexus.ui.groupchat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyExtractorTest {

    @Test
    fun parsesWaitingAndNullInputs() {
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("WAITING"))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("\"WAITING\""))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult(null))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("null"))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult(""))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("\"OK:   \""))
    }

    @Test
    fun parsesUnquotedAndJsonQuotedOkResults() {
        assertEquals(ExtractResult.Found("teks"), ReplyExtractor.parseResult("OK:teks"))
        assertEquals(ExtractResult.Found("teks"), ReplyExtractor.parseResult("\"OK:teks\""))
        assertEquals(
            ExtractResult.Found("baris 1\n\"kutipan\""),
            ReplyExtractor.parseResult("\"OK:baris 1\\n\\\"kutipan\\\"\"")
        )
    }

    @Test
    fun buildExtractScriptContainsFallbackAndWaiting() {
        val script = ReplyExtractor.buildExtractScript("prompt awal")
        assertTrue(script.contains("WAITING"))
        assertTrue(script.contains("OK:"))
        assertTrue(script.contains("try{"))
    }

    @Test
    fun parsesTextContainingColonsWithoutDroppingContentOrKeepingOkPrefix() {
        val unquoted = ReplyExtractor.parseResult("OK:Jam 10:30: selesai")
        assertEquals(ExtractResult.Found("Jam 10:30: selesai"), unquoted)

        val quoted = ReplyExtractor.parseResult("\"OK:kunci: nilai: ekstra\"")
        assertEquals(ExtractResult.Found("kunci: nilai: ekstra"), quoted)

        val nestedOk = ReplyExtractor.parseResult("\"OK:OK:berlapis\"")
        assertEquals(ExtractResult.Found("OK:berlapis"), nestedOk)
    }

    @Test
    fun parsesJsonUnicodeAndWhitespaceEscapesSafely() {
        val result = ReplyExtractor.parseResult("\"OK:tab\\there\\u0021\\\\slash\\/end\"")
        assertEquals(ExtractResult.Found("tab\there!\\slash/end"), result)
    }

    @Test
    fun handlesWhitespaceNullAndMalformedQuoteSafely() {
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("  null  "))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("\""))
        assertEquals(ExtractResult.Waiting, ReplyExtractor.parseResult("OK:"))
    }
}
