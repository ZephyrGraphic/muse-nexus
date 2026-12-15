package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity

/**
 * Pure-Kotlin orchestration policies (unit-tested):
 * - Proxy-aware concurrency guard (ProxyController is app-wide on Android).
 * - Speaker turn selection for Roundtable and Review/Critique chains.
 */
object OrchestratorPolicy {

    /**
     * Parallel WebView execution is safe ONLY when all participating accounts
     * share the exact same proxy configuration (including all having no proxy).
     */
    fun canRunInParallel(accounts: List<AccountEntity>): Boolean {
        if (accounts.size <= 1) return true
        val distinctProxies = accounts.map { (it.proxyHost?.trim()?.lowercase() ?: "") to (it.proxyPort ?: 0) }.toSet()
        return distinctProxies.size <= 1
    }

    /** Picks the next active non-muted speaker in Roundtable order, avoiding repeating [lastSpeakerId]. */
    fun selectNextRoundtableSpeaker(
        lastSpeakerId: String?,
        members: List<GroupMemberEntity>
    ): GroupMemberEntity? {
        val active = members.filterNot { it.isMuted }.sortedBy { it.orderIndex }
        if (active.isEmpty()) return null
        if (lastSpeakerId == null) return active.first()
        if (active.size == 1) return null // Prevent 1-agent infinite self-talk in Roundtable
        val lastIdx = active.indexOfFirst { it.accountId == lastSpeakerId }
        return if (lastIdx < 0) active.first() else active[(lastIdx + 1) % active.size]
    }

    /**
     * Review & Critique turn assignment:
     * - Turn 0: Member 0 produces initial draft.
     * - Turn 1..(N-1): Other member(s) critique & find gaps.
     * - Turn N: Member 0 revises & synthesizes final output.
     * - Further turns (if maxAutoTurns allows): continue critique/revise cycle.
     */
    fun selectReviewTurn(
        turnIndex: Int,
        members: List<GroupMemberEntity>
    ): Pair<GroupMemberEntity, String>? {
        val active = members.filterNot { it.isMuted }.sortedBy { it.orderIndex }
        if (active.isEmpty()) return null
        if (active.size == 1) {
            return if (turnIndex == 0) {
                active[0] to "Susun jawaban lengkap dan terstruktur."
            } else null
        }
        val cycleLen = active.size + 1 // Author -> Reviewers (1..N-1) -> Author revise
        val pos = turnIndex % cycleLen
        return when {
            pos == 0 -> active[0] to "Buat draf awal yang jelas dan langsung bisa ditinjau anggota lain."
            pos < active.size -> active[pos] to "Tinjau dan kritik jawaban sebelumnya: temukan celah, kesalahan, atau perbaikan konkret."
            else -> active[0] to "Revisi dan sempurnakan jawabanmu berdasarkan seluruh kritik di atas, lalu berikan versi final."
        }
    }
}
