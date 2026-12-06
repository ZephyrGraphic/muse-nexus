package com.zephyrgraphic.musenexus.ui.groupchat

/**
 * Pure-Kotlin prompt composer for RELAY mode: combines the previous agent's
 * reply with the shared task so the next agent in the chain can build on it.
 */
object RelayComposer {

    private const val TRUNCATED_MARKER = "…[dipotong]"

    fun compose(
        task: String,
        fromName: String,
        reply: String,
        maxReplyChars: Int = 4000
    ): String {
        val trimmedReply = reply.trim()
        if (trimmedReply.isEmpty()) return task

        val limit = maxReplyChars.coerceAtLeast(0)
        val boundedReply = if (trimmedReply.length > limit) {
            trimmedReply.take(limit) + TRUNCATED_MARKER
        } else {
            trimmedReply
        }

        return buildString {
            append("Berikut hasil dari agen sebelumnya (")
            append(fromName)
            append("):\n\n")
            append(boundedReply)
            append("\n\nTugas bersama: ")
            append(task)
            append("\n\nLanjutkan tugas ini dari hasil di atas: sempurnakan, koreksi bila perlu, dan berikan hasil akhirmu.")
        }
    }
}
