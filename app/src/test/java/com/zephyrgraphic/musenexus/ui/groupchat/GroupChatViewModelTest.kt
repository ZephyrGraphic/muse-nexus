package com.zephyrgraphic.musenexus.ui.groupchat

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupChatViewModelTest {

    private fun account(id: String, name: String) = AccountEntity(
        id = id,
        displayName = name,
        profileId = "profile_$id"
    )

    private val accounts = listOf(
        account("a1", "Agen 1"),
        account("a2", "Agen 2"),
        account("a3", "Agen 3")
    )

    @Test
    fun selectedOrderRemainsConsistentWithSelectedIdsAcrossRandomOperations() {
        val vm = GroupChatViewModel()

        vm.toggleSelection("a3")
        vm.toggleSelection("a1")
        assertEquals(setOf("a3", "a1"), vm.uiState.value.selectedIds)
        assertEquals(listOf("a3", "a1"), vm.uiState.value.selectedOrder)

        // Deselect a3 then re-add a3: moves to the end of selectedOrder.
        vm.toggleSelection("a3")
        assertEquals(setOf("a1"), vm.uiState.value.selectedIds)
        assertEquals(listOf("a1"), vm.uiState.value.selectedOrder)

        vm.toggleSelection("a2")
        vm.toggleSelection("a3")
        assertEquals(setOf("a1", "a2", "a3"), vm.uiState.value.selectedIds)
        assertEquals(listOf("a1", "a2", "a3"), vm.uiState.value.selectedOrder)

        // selectAll replaces with accounts order and keeps sets identical.
        vm.clearSelection()
        assertTrue(vm.uiState.value.selectedIds.isEmpty())
        assertTrue(vm.uiState.value.selectedOrder.isEmpty())

        vm.selectAll(accounts)
        assertEquals(setOf("a1", "a2", "a3"), vm.uiState.value.selectedIds)
        assertEquals(listOf("a1", "a2", "a3"), vm.uiState.value.selectedOrder)

        vm.toggleSelection("a2")
        assertEquals(setOf("a1", "a3"), vm.uiState.value.selectedIds)
        assertEquals(listOf("a1", "a3"), vm.uiState.value.selectedOrder)
        assertEquals(vm.uiState.value.selectedIds, vm.uiState.value.selectedOrder.toSet())
        assertEquals(vm.uiState.value.selectedIds.size, vm.uiState.value.selectedOrder.size)
    }

    @Test
    fun startRelayOrdersItemsBySelectedOrderAndSeedsOnlyFirstPrompt() {
        val vm = GroupChatViewModel()
        vm.setPrompt("Tugas estafet")
        vm.toggleSelection("a3")
        vm.toggleSelection("a1")
        vm.toggleSelection("a2")

        vm.startRelay(accounts)
        val state = vm.uiState.value

        assertEquals(GroupMode.RELAY, state.mode)
        assertTrue(state.broadcastActive)
        assertEquals(0, state.broadcastIndex)
        assertEquals(listOf("a3", "a1", "a2"), state.broadcastItems.map { it.account.id })
        assertEquals("Tugas estafet", state.broadcastItems[0].promptText)
        assertEquals("", state.broadcastItems[1].promptText)
        assertEquals("", state.broadcastItems[2].promptText)
    }

    @Test
    fun recordRelayReplyPopulatesNextItemAndDoesNotMutateOrCrashOnLastItem() {
        val vm = GroupChatViewModel()
        vm.setPrompt("Buat outline")
        vm.toggleSelection("a2")
        vm.toggleSelection("a1")
        vm.startRelay(accounts)

        // First agent replies -> second item receives composed prompt.
        vm.recordRelayReply("Outline versi 1")
        val afterFirst = vm.uiState.value
        val expectedSecondPrompt = RelayComposer.compose(
            task = "Buat outline",
            fromName = "Agen 2",
            reply = "Outline versi 1"
        )
        assertEquals("Buat outline", afterFirst.broadcastItems[0].promptText)
        assertEquals(expectedSecondPrompt, afterFirst.broadcastItems[1].promptText)
        assertEquals(1, afterFirst.relayReplies.size)
        assertEquals("a2", afterFirst.relayReplies[0].accountId)
        assertEquals("Outline versi 1", afterFirst.relayReplies[0].text)

        // Advance to last item and record its reply -> no crash, promptText unchanged.
        val finishedFirst = vm.advance(BroadcastStatus.SENT)
        assertFalse(finishedFirst)
        assertEquals(1, vm.uiState.value.broadcastIndex)

        vm.recordRelayReply("Outline final")
        val afterLast = vm.uiState.value
        assertEquals(expectedSecondPrompt, afterLast.broadcastItems[1].promptText)
        assertEquals(2, afterLast.relayReplies.size)
        assertEquals("a1", afterLast.relayReplies[1].accountId)
        assertEquals("Outline final", afterLast.relayReplies[1].text)
    }

    @Test
    fun skipInRelayDoesNotRecordFakeReplyAndPassesOriginalPromptToNextAgent() {
        val vm = GroupChatViewModel()
        vm.setPrompt("Tugas awal")
        vm.toggleSelection("a1")
        vm.toggleSelection("a2")
        vm.startRelay(accounts)
        vm.updateCurrent(BroadcastStatus.SENT, "Prompt terkirim otomatis")

        val finished = vm.advance(BroadcastStatus.SKIPPED)
        val state = vm.uiState.value

        assertFalse(finished)
        assertEquals(BroadcastStatus.SKIPPED, state.broadcastItems[0].status)
        assertTrue(state.relayReplies.isEmpty())
        assertEquals(1, state.broadcastIndex)
        assertEquals("Tugas awal", state.broadcastItems[1].promptText)
    }

    @Test
    fun broadcastModePreservesBehaviorWithSamePromptForAllSelectedItems() {
        val vm = GroupChatViewModel()
        vm.setPrompt("Halo semua agen")
        vm.toggleSelection("a3")
        vm.toggleSelection("a1")

        vm.startBroadcast(accounts)
        val state = vm.uiState.value

        assertEquals(GroupMode.BROADCAST, state.mode)
        assertTrue(state.broadcastActive)
        assertEquals(0, state.broadcastIndex)
        assertEquals(2, state.broadcastItems.size)
        assertTrue(state.broadcastItems.all { it.promptText == "Halo semua agen" })
        assertTrue(state.relayReplies.isEmpty())
    }

    @Test
    fun startPoolDistributesPromptsRoundRobinUsingSelectedOrder() {
        val vm = GroupChatViewModel()
        vm.toggleSelection("a2")
        vm.toggleSelection("a1")
        vm.setPoolPrompts("P1\n\nP2\r\nP3")

        vm.startPool(accounts)
        val state = vm.uiState.value

        assertEquals(GroupMode.POOL, state.mode)
        assertTrue(state.broadcastActive)
        assertEquals(listOf("a2", "a1", "a2"), state.broadcastItems.map { it.account.id })
        assertEquals(listOf("P1", "P2", "P3"), state.broadcastItems.map { it.promptText })
    }
}
