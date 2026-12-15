package com.zephyrgraphic.musenexus.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalSafetyPolicyTest {

    @Test
    fun allowsSafeReadAndSearchOperations() {
        val d = ApprovalSafetyPolicy.evaluate(
            summary = "Web Search: Kotlin Coroutines Flow",
            hint = "GET https://kotlinlang.org/docs",
            availableDecisions = listOf("allow_once", "deny")
        )
        assertTrue(d.shouldAutoApprove)
        assertEquals("allow_once", d.wireDecision)
    }

    @Test
    fun blocksDestructiveAuthAndPaymentOperations() {
        val riskyCases = listOf(
            "Delete all files" to "rm -rf /workspace",
            "Checkout payment" to "charge credit card",
            "Logout session" to "sign out user account",
            "Reveal password" to "dump api_key secret",
            "Hapus data produksi" to "konfirmasi pembayaran dompet"
        )
        for ((summary, hint) in riskyCases) {
            val d = ApprovalSafetyPolicy.evaluate(summary, hint, listOf("allow_once", "deny"))
            assertFalse("Expected block for: $summary", d.shouldAutoApprove)
            assertEquals("deny", d.wireDecision)
        }
    }
}
