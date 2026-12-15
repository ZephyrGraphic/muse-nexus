package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.GroupMessageEntity
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.local.SenderType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeltaContextComposerTest {

    private fun msg(
        id: Long,
        type: SenderType,
        accId: String?,
        name: String,
        text: String
    ) = GroupMessageEntity(
        id = id,
        roomId = "room1",
        senderType = type.name,
        senderAccountId = accId,
        senderName = name,
        content = text
    )

    @Test
    fun dedicatedThreadSendsOnlyDeltaAndSkipsRecipientOwnMessages() {
        val all = listOf(
            msg(1, SenderType.USER, null, "Haikal", "Pesan lama banget"),
            msg(2, SenderType.AGENT, "a1", "Muse A", "Jawaban lamaku"),
            msg(3, SenderType.AGENT, "a2", "Muse B", "Tanggapan baru dari B"),
            msg(4, SenderType.USER, null, "Haikal", "Lanjutkan poin B")
        )
        val delta = listOf(all[1], all[2], all[3])

        val prompt = DeltaContextComposer.composeForTurn(
            roomName = "Tim Riset",
            roomMode = RoomMode.ROUNDTABLE,
            recipientAccountId = "a1",
            recipientName = "Muse A",
            recipientRole = "Arsitek Sistem",
            hasDedicatedThread = true,
            deltaMessages = delta,
            recentWindowMessages = all
        )

        assertTrue(prompt.contains("[Grup: Tim Riset | Mode: Roundtable A2A]"))
        assertTrue(prompt.contains("[Peranmu (Muse A): Arsitek Sistem]"))
        assertTrue(prompt.contains("[Muse B]: Tanggapan baru dari B"))
        assertTrue(prompt.contains("[Haikal]: Lanjutkan poin B"))
        assertFalse(prompt.contains("Pesan lama banget"))
        assertFalse(prompt.contains("Jawaban lamaku"))
    }

    @Test
    fun freshThreadFallsBackToSlidingWindow() {
        val all = (1L..10L).map { i ->
            msg(i, SenderType.USER, null, "Haikal", "Pesan #$i")
        }

        val prompt = DeltaContextComposer.composeForTurn(
            roomName = "Diskusi",
            roomMode = RoomMode.MENTION,
            recipientAccountId = "a2",
            recipientName = "Muse B",
            recipientRole = null,
            hasDedicatedThread = false,
            deltaMessages = emptyList(),
            recentWindowMessages = all,
            fallbackWindowSize = 3
        )

        assertFalse(prompt.contains("Pesan #7"))
        assertTrue(prompt.contains("Pesan #8"))
        assertTrue(prompt.contains("Pesan #9"))
        assertTrue(prompt.contains("Pesan #10"))
    }

    @Test
    fun detectsStopSignalsCaseInsensitively() {
        assertTrue(DeltaContextComposer.containsStopSignal("Pembahasan cukup [SELESAI]"))
        assertTrue(DeltaContextComposer.containsStopSignal("oke [pass]"))
        assertTrue(DeltaContextComposer.containsStopSignal("Final [DONE]"))
        assertFalse(DeltaContextComposer.containsStopSignal("Masih perlu revisi lagi"))
    }
}
