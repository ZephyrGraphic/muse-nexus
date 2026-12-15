package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.GroupMessageEntity
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.local.SenderType

/**
 * Pure-Kotlin prompt composer for Persistent Group Rooms (v2.0).
 *
 * Strategy (locked in Q4):
 * - When a member already owns a dedicated Muse.ai threadUrl for this room,
 *   inject ONLY unseen delta messages since [lastSyncedMessageId] with clear
 *   speaker labels so context stays compact and accurate.
 * - When a member has no dedicated threadUrl yet (first turn or reset), fall
 *   back to a sliding window of the latest [fallbackWindowSize] messages.
 */
object DeltaContextComposer {

    private val STOP_KEYWORDS = listOf("[SELESAI]", "[PASS]", "[DONE]", "[STOP]")

    fun containsStopSignal(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return STOP_KEYWORDS.any { kw -> text.contains(kw, ignoreCase = true) }
    }

    fun composeForTurn(
        roomName: String,
        roomMode: RoomMode,
        recipientAccountId: String,
        recipientName: String,
        recipientRole: String?,
        hasDedicatedThread: Boolean,
        deltaMessages: List<GroupMessageEntity>,
        recentWindowMessages: List<GroupMessageEntity>,
        reviewPhaseHint: String? = null,
        maxChars: Int = 6000,
        fallbackWindowSize: Int = 8
    ): String {
        val rawFeed = if (hasDedicatedThread && deltaMessages.isNotEmpty()) {
            deltaMessages.filterNot {
                it.parsedSenderType() == SenderType.AGENT && it.senderAccountId == recipientAccountId
            }.ifEmpty { deltaMessages }
        } else {
            recentWindowMessages.takeLast(fallbackWindowSize.coerceAtLeast(1))
        }

        val effectiveMessages = rawFeed.filter {
            it.content.isNotBlank() && it.parsedSenderType() != SenderType.SYSTEM
        }

        val header = buildString {
            append("[Grup: ").append(roomName).append(" | Mode: ").append(roomMode.label).append("]\n")
            if (!recipientRole.isNullOrBlank()) {
                append("[Peranmu (").append(recipientName).append("): ").append(recipientRole.trim()).append("]\n")
            } else {
                append("[Identitasmu di grup: ").append(recipientName).append("]\n")
            }
            if (!reviewPhaseHint.isNullOrBlank()) {
                append("[Instruksi giliran ini: ").append(reviewPhaseHint.trim()).append("]\n")
            }
            if (roomMode == RoomMode.ROUNDTABLE || roomMode == RoomMode.REVIEW) {
                append("Aturan: Tanggapi percakapan terbaru di bawah ini secara langsung. ")
                append("Jika topik sudah tuntas dan tidak perlu giliran lanjutan, tutup jawabanmu dengan [SELESAI].\n")
            }
            append("\n")
        }

        val bodyBudget = (maxChars - header.length).coerceAtLeast(256)
        val formattedLines = effectiveMessages.map { msg ->
            val label = when (msg.parsedSenderType()) {
                SenderType.USER -> msg.senderName.ifBlank { "Pengguna" }
                SenderType.AGENT -> msg.senderName
                SenderType.SYSTEM -> "Sistem"
            }
            "[$label]: ${msg.content.trim()}"
        }

        val body = buildBoundedTranscript(formattedLines, bodyBudget)
        return if (body.isBlank()) {
            header.trimEnd()
        } else {
            "${header}Percakapan terbaru:\n$body"
        }
    }

    private fun buildBoundedTranscript(lines: List<String>, maxChars: Int): String {
        if (lines.isEmpty()) return ""
        val selected = ArrayDeque<String>()
        var used = 0
        for (idx in lines.indices.reversed()) {
            val line = lines[idx]
            val cost = line.length + if (selected.isEmpty()) 0 else 2
            if (used + cost <= maxChars) {
                selected.addFirst(line)
                used += cost
            } else if (selected.isEmpty()) {
                // Always include at least the latest message, bounded to budget.
                val clipped = line.take((maxChars - 12).coerceAtLeast(32)) + "…[dipotong]"
                selected.addFirst(clipped)
                break
            } else {
                break
            }
        }
        return selected.joinToString("\n\n")
    }
}
