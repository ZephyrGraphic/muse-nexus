package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.AccountEntity

/**
 * Pure-Kotlin @Mention parser for Group Room @Mention Routing (v2.0).
 * Supports multi-word account names (longest-name-first matching), `@all` / `@semua`,
 * and excludes the speaking account to avoid self-mention loops.
 */
object MentionRouter {

    private val ALL_TOKENS = listOf("@all", "@semua")

    fun resolveTargets(
        text: String,
        candidates: List<AccountEntity>,
        excludeAccountId: String? = null
    ): List<AccountEntity> {
        if (text.isBlank() || candidates.isEmpty()) return emptyList()
        val eligible = candidates.filter { it.id != excludeAccountId }
        if (eligible.isEmpty()) return emptyList()

        val lower = text.lowercase()
        val mentionsAll = ALL_TOKENS.any { token ->
            val idx = lower.indexOf(token)
            if (idx < 0) false else {
                val beforeOk = idx == 0 || !lower[idx - 1].isLetterOrDigit()
                val afterIdx = idx + token.length
                val afterOk = afterIdx >= lower.length || !lower[afterIdx].isLetterOrDigit()
                beforeOk && afterOk
            }
        }
        if (mentionsAll) return eligible

        // Sort longest displayName first and mask consumed spans so "@Akun Utama"
        // never falsely double-matches shorter prefix "@Akun".
        val sortedByLength = eligible.sortedByDescending { it.displayName.trim().length }
        val working = lower.toCharArray()
        val matched = linkedMapOf<String, Int>()
        for (account in sortedByLength) {
            val name = account.displayName.trim()
            if (name.isEmpty()) continue
            val needle = "@${name.lowercase()}"
            val pos = findAndMaskToken(working, needle)
            if (pos >= 0) {
                matched[account.id] = pos
            } else {
                // Also support whitespace-stripped handle form like @AkunUtama
                val compact = "@${name.lowercase().replace(" ", "")}"
                if (compact != needle) {
                    val compactPos = findAndMaskToken(working, compact)
                    if (compactPos >= 0) matched[account.id] = compactPos
                }
            }
        }
        return matched.entries
            .sortedBy { it.value }
            .mapNotNull { entry -> eligible.firstOrNull { it.id == entry.key } }
    }

    private fun findAndMaskToken(buf: CharArray, needle: String): Int {
        val haystack = String(buf)
        var firstPos = -1
        var from = 0
        while (from <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, from)
            if (idx < 0) break
            val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val afterIdx = idx + needle.length
            val afterOk = afterIdx >= haystack.length || !haystack[afterIdx].isLetterOrDigit()
            if (beforeOk && afterOk) {
                if (firstPos < 0) firstPos = idx
                for (k in idx until afterIdx) buf[k] = ' '
                from = afterIdx
            } else {
                from = idx + 1
            }
        }
        return firstPos
    }
}
