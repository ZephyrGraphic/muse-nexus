package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPolicyTest {

    private fun acc(id: String, host: String? = null, port: Int? = null) = AccountEntity(
        id = id,
        displayName = "Acc $id",
        profileId = "p_$id",
        proxyHost = host,
        proxyPort = port
    )

    @Test
    fun parallelAllowedOnlyWhenProxyConfigMatchesAcrossParticipants() {
        assertTrue(OrchestratorPolicy.canRunInParallel(listOf(acc("1"), acc("2"))))
        assertTrue(OrchestratorPolicy.canRunInParallel(listOf(acc("1", "1.2.3.4", 8080), acc("2", "1.2.3.4", 8080))))
        assertFalse(OrchestratorPolicy.canRunInParallel(listOf(acc("1", "1.2.3.4", 8080), acc("2"))))
        assertFalse(OrchestratorPolicy.canRunInParallel(listOf(acc("1", "1.2.3.4", 8080), acc("2", "5.6.7.8", 8080))))
    }

    @Test
    fun roundtableCyclesActiveMembersAndSkipsMuted() {
        val members = listOf(
            GroupMemberEntity("r", "a1", orderIndex = 0),
            GroupMemberEntity("r", "a2", orderIndex = 1, isMuted = true),
            GroupMemberEntity("r", "a3", orderIndex = 2)
        )
        assertEquals("a1", OrchestratorPolicy.selectNextRoundtableSpeaker(null, members)?.accountId)
        assertEquals("a3", OrchestratorPolicy.selectNextRoundtableSpeaker("a1", members)?.accountId)
        assertEquals("a1", OrchestratorPolicy.selectNextRoundtableSpeaker("a3", members)?.accountId)

        // Single active member must not self-loop infinitely
        val single = listOf(GroupMemberEntity("r", "a1", orderIndex = 0))
        assertEquals("a1", OrchestratorPolicy.selectNextRoundtableSpeaker(null, single)?.accountId)
        assertNull(OrchestratorPolicy.selectNextRoundtableSpeaker("a1", single))
    }

    @Test
    fun reviewTurnFollowsAuthorCritiqueReviseOrder() {
        val members = listOf(
            GroupMemberEntity("r", "author", orderIndex = 0),
            GroupMemberEntity("r", "critic", orderIndex = 1)
        )
        val t0 = OrchestratorPolicy.selectReviewTurn(0, members)!!
        val t1 = OrchestratorPolicy.selectReviewTurn(1, members)!!
        val t2 = OrchestratorPolicy.selectReviewTurn(2, members)!!
        assertEquals("author", t0.first.accountId)
        assertEquals("critic", t1.first.accountId)
        assertEquals("author", t2.first.accountId)
        assertTrue(t0.second.contains("draf", ignoreCase = true))
        assertTrue(t1.second.contains("kritik", ignoreCase = true))
        assertTrue(t2.second.contains("Revisi", ignoreCase = true))
    }
}
