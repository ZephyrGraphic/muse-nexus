package com.zephyrgraphic.musenexus.ui.groupchat

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoolDistributorTest {

    private fun account(id: String, name: String) = AccountEntity(
        id = id,
        displayName = name,
        profileId = "profile_$id"
    )

    @Test
    fun parsePromptsTrimsAndDropsBlankLines() {
        val raw = "\n  Prompt 1  \n\n   \r\nPrompt 2\n\tPrompt 3\t\n"
        assertEquals(
            listOf("Prompt 1", "Prompt 2", "Prompt 3"),
            PoolDistributor.parsePrompts(raw)
        )
    }

    @Test
    fun assignRoundRobinDistributesFivePromptsAcrossTwoAccounts() {
        val accounts = listOf(account("a1", "Agen 1"), account("a2", "Agen 2"))
        val prompts = listOf("P1", "P2", "P3", "P4", "P5")

        val assigned = PoolDistributor.assign(prompts, accounts)

        assertEquals(5, assigned.size)
        assertEquals(listOf("a1", "a2", "a1", "a2", "a1"), assigned.map { it.account.id })
        assertEquals(prompts, assigned.map { it.promptText })
        assertEquals(3, assigned.count { it.account.id == "a1" })
        assertEquals(2, assigned.count { it.account.id == "a2" })
    }

    @Test
    fun assignReturnsEmptyWhenPromptsOrAccountsEmpty() {
        val accounts = listOf(account("a1", "Agen 1"))
        assertTrue(PoolDistributor.assign(emptyList(), accounts).isEmpty())
        assertTrue(PoolDistributor.assign(listOf("P1"), emptyList()).isEmpty())
        assertTrue(PoolDistributor.parsePrompts("   \n\n  ").isEmpty())
    }

    @Test
    fun assignRoundRobinOnePromptAcrossThreeAccounts() {
        val accounts = listOf(
            account("a1", "Agen 1"),
            account("a2", "Agen 2"),
            account("a3", "Agen 3")
        )
        val assigned = PoolDistributor.assign(listOf("P1"), accounts)

        assertEquals(1, assigned.size)
        assertEquals("a1", assigned[0].account.id)
        assertEquals("P1", assigned[0].promptText)
        assertEquals(BroadcastStatus.QUEUED, assigned[0].status)
    }

    @Test
    fun assignRoundRobinFourPromptsAcrossFourAccountsIsOneToOne() {
        val accounts = listOf(
            account("a1", "Agen 1"),
            account("a2", "Agen 2"),
            account("a3", "Agen 3"),
            account("a4", "Agen 4")
        )
        val prompts = listOf("P1", "P2", "P3", "P4")
        val assigned = PoolDistributor.assign(prompts, accounts)

        assertEquals(4, assigned.size)
        assertEquals(listOf("a1", "a2", "a3", "a4"), assigned.map { it.account.id })
        assertEquals(prompts, assigned.map { it.promptText })
        assertTrue(assigned.all { it.status == BroadcastStatus.QUEUED && it.note == null })
    }
}
