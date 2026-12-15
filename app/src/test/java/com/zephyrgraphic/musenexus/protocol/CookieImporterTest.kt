package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.data.local.ProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieImporterTest {

    @Test
    fun parsesNetscapeFormatAndFiltersToAllowedDomains() {
        val netscape = """
            # Netscape HTTP Cookie File
            .muse.ai	TRUE	/	TRUE	1893456000	__Secure-session	tok_abc123
            #HttpOnly_.meta.com	TRUE	/	TRUE	1893456000	c_user	998877
            .evil.example	TRUE	/	TRUE	1893456000	steal	nope
        """.trimIndent()

        val parsed = CookieImporter.parse(netscape)
        assertEquals(2, parsed.size)
        assertEquals("__Secure-session", parsed[0].name)
        assertEquals("tok_abc123", parsed[0].value)
        assertEquals("c_user", parsed[1].name)
        assertTrue(parsed[1].httpOnly)
    }

    @Test
    fun parsesJsonArrayAndRawCookieHeader() {
        val json = """
            [
              {"name":"session_id","value":"xyz","domain":".muse.ai","path":"/","secure":true,"httpOnly":true},
              {"name":"other","value":"123","domain":".unrelated.org"}
            ]
        """.trimIndent()
        val fromJson = CookieImporter.parse(json)
        assertEquals(1, fromJson.size)
        assertEquals("session_id", fromJson[0].name)
        assertTrue(fromJson[0].toSetCookieHeader().contains("HttpOnly"))

        val header = "Cookie: a=1; session=secret_val"
        val fromHeader = CookieImporter.parse(
            rawInput = header,
            defaultDomain = "chatgpt.com",
            allowedDomains = CookieImporter.allowedDomainsFor(ProviderType.CUSTOM_SITE, "https://chatgpt.com/c/1")
        )
        assertEquals(2, fromHeader.size)
        assertEquals(".chatgpt.com", fromHeader[0].domain)
        assertEquals("secret_val", fromHeader[1].value)
    }
}
