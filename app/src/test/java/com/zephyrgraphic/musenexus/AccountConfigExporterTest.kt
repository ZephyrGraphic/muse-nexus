package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.export.AccountConfigExporter
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountConfigExporterTest {

    private fun account(name: String, email: String?) = AccountEntity(
        displayName = name, email = email, profileId = "muse_test_$name"
    )

    @Test
    fun roundTripPreservesNamesAndEmails() {
        val json = AccountConfigExporter.toJson(
            listOf(account("Utama", "a@example.com"), account("Cadangan", null))
        )
        val parsed = AccountConfigExporter.parseJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Utama", parsed[0].displayName)
        assertEquals("a@example.com", parsed[0].email)
        assertEquals("Cadangan", parsed[1].displayName)
        assertEquals(null, parsed[1].email)
    }

    @Test
    fun exportContainsNoProfileOrSessionData() {
        val json = AccountConfigExporter.toJson(listOf(account("Utama", "a@example.com")))
        assertFalse(json.contains("muse_test_"))
        assertFalse(json.contains("profileId"))
        assertFalse(json.lowercase().contains("cookie"))
    }

    @Test
    fun namesWithQuotesSurviveRoundTrip() {
        val json = AccountConfigExporter.toJson(listOf(account("Akun \"Spesial\"", null)))
        val parsed = AccountConfigExporter.parseJson(json)
        assertEquals(1, parsed.size)
        assertEquals("Akun \"Spesial\"", parsed[0].displayName)
        assertTrue(json.contains("\\\""))
    }

    @Test
    fun garbageInputParsesToEmpty() {
        assertTrue(AccountConfigExporter.parseJson("bukan json").isEmpty())
        assertTrue(AccountConfigExporter.parseJson("{}").isEmpty())
    }
}
