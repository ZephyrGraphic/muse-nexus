package com.zephyrgraphic.musenexus.ui.groupchat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayComposerTest {

    @Test
    fun composeIncludesAgentNameReplyAndTask() {
        val result = RelayComposer.compose(
            task = "Buat ringkasan artikel",
            fromName = "Agen Alpha",
            reply = "Ini draf pertama."
        )
        assertTrue(result.contains("Berikut hasil dari agen sebelumnya (Agen Alpha):"))
        assertTrue(result.contains("Ini draf pertama."))
        assertTrue(result.contains("Tugas bersama: Buat ringkasan artikel"))
        assertTrue(result.contains("Lanjutkan tugas ini dari hasil di atas: sempurnakan, koreksi bila perlu, dan berikan hasil akhirmu."))
        assertFalse(result.contains("…[dipotong]"))
    }

    @Test
    fun blankReplyReturnsTaskAsIs() {
        val task = "Tugas asli tanpa balasan"
        assertEquals(task, RelayComposer.compose(task = task, fromName = "Agen A", reply = ""))
        assertEquals(task, RelayComposer.compose(task = task, fromName = "Agen A", reply = "   \n\t  "))
    }

    @Test
    fun truncatesReplyAtMaxReplyCharsWithMarker() {
        val longReply = "x".repeat(120)
        val result = RelayComposer.compose(
            task = "Sempurnakan",
            fromName = "Agen B",
            reply = longReply,
            maxReplyChars = 50
        )
        assertTrue(result.contains("x".repeat(50) + "…[dipotong]"))
        assertFalse(result.contains("x".repeat(51)))
    }

    @Test
    fun composeMatchesExactTemplateSpecification() {
        val expected = "Berikut hasil dari agen sebelumnya (Agen Alpha):\n\n" +
            "Draf awal\n\n" +
            "Tugas bersama: Buat ringkasan\n\n" +
            "Lanjutkan tugas ini dari hasil di atas: sempurnakan, koreksi bila perlu, dan berikan hasil akhirmu."
        val actual = RelayComposer.compose(
            task = "Buat ringkasan",
            fromName = "Agen Alpha",
            reply = "  Draf awal  "
        )
        assertEquals(expected, actual)
    }

    @Test
    fun doesNotTruncateWhenReplyLengthEqualsMaxReplyChars() {
        val exactReply = "a".repeat(50)
        val result = RelayComposer.compose(
            task = "Sempurnakan",
            fromName = "Agen B",
            reply = exactReply,
            maxReplyChars = 50
        )
        assertTrue(result.contains(exactReply))
        assertFalse(result.contains("…[dipotong]"))
    }

    @Test
    fun emptyTaskWithNonBlankReplyStillProducesSensibleOutput() {
        val result = RelayComposer.compose(
            task = "",
            fromName = "Agen C",
            reply = "Ringkasan selesai."
        )
        assertTrue(result.contains("Berikut hasil dari agen sebelumnya (Agen C):"))
        assertTrue(result.contains("Ringkasan selesai."))
        assertTrue(result.contains("Tugas bersama: "))
        assertTrue(result.contains("Lanjutkan tugas ini dari hasil di atas:"))
    }

    @Test
    fun negativeMaxReplyCharsCoercesToZeroWithoutCrashing() {
        val result = RelayComposer.compose(
            task = "Uji batas",
            fromName = "Agen D",
            reply = "Isi balasan",
            maxReplyChars = -5
        )
        assertTrue(result.contains("…[dipotong]"))
        assertFalse(result.contains("Isi balasan"))
    }
}
