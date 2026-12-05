package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.webview.QuotaDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuotaDetectorTest {

    @Test
    fun findsIndonesianQuotaLine() {
        val text = "Selamat datang\nSisa kuota: 12 pesan hari ini\nPengaturan"
        assertEquals("Sisa kuota: 12 pesan hari ini", QuotaDetector.parseQuota(text))
    }

    @Test
    fun findsPercentUsageLine() {
        val text = "Dashboard\nYou have used 45% of your message limit\nUpgrade"
        assertEquals("You have used 45% of your message limit", QuotaDetector.parseQuota(text))
    }

    @Test
    fun returnsNullWhenNoQuotaText() {
        assertNull(QuotaDetector.parseQuota("Halo, mau ngobrol apa hari ini?"))
        assertNull(QuotaDetector.parseQuota(null))
        assertNull(QuotaDetector.parseQuota(""))
    }

    @Test
    fun parseResultUnwrapsJsonString() {
        val raw = "\"Baris satu\\nRemaining: 3 messages\\nBaris lain\""
        assertEquals("Remaining: 3 messages", QuotaDetector.parseResult(raw))
    }
}
