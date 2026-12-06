package com.zephyrgraphic.musenexus.ui.groupchat

import androidx.lifecycle.ViewModel
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class BroadcastStatus { QUEUED, LOADING, SENT, NEEDS_MANUAL, FAILED, SKIPPED, DONE }

enum class GroupMode { BROADCAST, RELAY, POOL }

data class RelayReply(
    val accountId: String,
    val accountName: String,
    val text: String
)

data class BroadcastItem(
    val account: AccountEntity,
    val status: BroadcastStatus = BroadcastStatus.QUEUED,
    val note: String? = null,
    val promptText: String = ""
)

data class GroupChatUiState(
    val selectedIds: Set<String> = emptySet(),
    val selectedOrder: List<String> = emptyList(),
    val mode: GroupMode = GroupMode.BROADCAST,
    val prompt: String = "",
    val poolPrompts: String = "",
    val broadcastItems: List<BroadcastItem> = emptyList(),
    val broadcastIndex: Int = 0,
    val broadcastActive: Boolean = false,
    val relayReplies: List<RelayReply> = emptyList()
)

/**
 * Activity-scoped (shared between GroupChatScreen and BroadcastScreen via
 * MainActivity) so the prompt/selection survive navigation without putting
 * user text into route arguments.
 */
@HiltViewModel
class GroupChatViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(GroupChatUiState())
    val uiState: StateFlow<GroupChatUiState> = _uiState.asStateFlow()

    fun toggleSelection(accountId: String) {
        _uiState.update { state ->
            if (accountId in state.selectedIds) {
                state.copy(
                    selectedIds = state.selectedIds - accountId,
                    selectedOrder = state.selectedOrder.filterNot { it == accountId }
                )
            } else {
                state.copy(
                    selectedIds = state.selectedIds + accountId,
                    selectedOrder = state.selectedOrder + accountId
                )
            }
        }
    }

    fun setPrompt(prompt: String) = _uiState.update { it.copy(prompt = prompt) }

    fun setMode(mode: GroupMode) = _uiState.update { it.copy(mode = mode) }

    fun setPoolPrompts(text: String) = _uiState.update { it.copy(poolPrompts = text) }

    fun selectAll(accounts: List<AccountEntity>) {
        val ids = accounts.map { it.id }
        _uiState.update { it.copy(selectedIds = ids.toSet(), selectedOrder = ids) }
    }

    fun clearSelection() = _uiState.update {
        it.copy(selectedIds = emptySet(), selectedOrder = emptyList())
    }

    private fun orderedSelectedAccounts(
        accounts: List<AccountEntity>,
        state: GroupChatUiState
    ): List<AccountEntity> {
        val byId = accounts.associateBy { it.id }
        val ordered = state.selectedOrder.mapNotNull { id ->
            if (id in state.selectedIds) byId[id] else null
        }
        val seen = ordered.mapTo(mutableSetOf()) { it.id }
        val extras = accounts.filter { it.id in state.selectedIds && it.id !in seen }
        return ordered + extras
    }

    fun startBroadcast(accounts: List<AccountEntity>) {
        val chosen = accounts.filter { it.id in _uiState.value.selectedIds }
        _uiState.update {
            it.copy(
                mode = GroupMode.BROADCAST,
                broadcastItems = chosen.map { acc -> BroadcastItem(account = acc, promptText = it.prompt) },
                broadcastIndex = 0,
                broadcastActive = chosen.isNotEmpty(),
                relayReplies = emptyList()
            )
        }
    }

    fun startRelay(accounts: List<AccountEntity>) {
        _uiState.update { state ->
            val chosen = orderedSelectedAccounts(accounts, state)
            val items = chosen.mapIndexed { idx, acc ->
                BroadcastItem(
                    account = acc,
                    promptText = if (idx == 0) state.prompt else ""
                )
            }
            state.copy(
                mode = GroupMode.RELAY,
                broadcastItems = items,
                broadcastIndex = 0,
                broadcastActive = items.isNotEmpty(),
                relayReplies = emptyList()
            )
        }
    }

    fun startPool(accounts: List<AccountEntity>) {
        _uiState.update { state ->
            val chosen = orderedSelectedAccounts(accounts, state)
            val prompts = PoolDistributor.parsePrompts(state.poolPrompts)
            val items = PoolDistributor.assign(prompts, chosen)
            state.copy(
                mode = GroupMode.POOL,
                broadcastItems = items,
                broadcastIndex = 0,
                broadcastActive = items.isNotEmpty(),
                relayReplies = emptyList()
            )
        }
    }

    fun recordRelayReply(text: String) {
        _uiState.update { state ->
            val items = state.broadcastItems.toMutableList()
            val i = state.broadcastIndex
            if (i !in items.indices) return@update state
            val current = items[i]
            val reply = RelayReply(
                accountId = current.account.id,
                accountName = current.account.displayName,
                text = text
            )
            val updatedReplies = state.relayReplies.filterNot { it.accountId == current.account.id } + reply
            val nextIdx = i + 1
            if (nextIdx in items.indices) {
                val nextPrompt = RelayComposer.compose(
                    task = state.prompt,
                    fromName = current.account.displayName,
                    reply = text
                )
                items[nextIdx] = items[nextIdx].copy(promptText = nextPrompt)
            }
            state.copy(
                broadcastItems = items,
                relayReplies = updatedReplies
            )
        }
    }

    fun updateCurrent(status: BroadcastStatus, note: String? = null) {
        _uiState.update { state ->
            val items = state.broadcastItems.toMutableList()
            val i = state.broadcastIndex
            if (i in items.indices) items[i] = items[i].copy(status = status, note = note)
            state.copy(broadcastItems = items)
        }
    }

    /** Mark current item with [finalStatus] and advance; returns true when finished. */
    fun advance(finalStatus: BroadcastStatus): Boolean {
        var finished = false
        _uiState.update { state ->
            val items = state.broadcastItems.toMutableList()
            val i = state.broadcastIndex
            if (i in items.indices) {
                if (items[i].status != BroadcastStatus.SENT ||
                    (state.mode == GroupMode.RELAY && finalStatus == BroadcastStatus.SKIPPED)
                ) {
                    items[i] = items[i].copy(status = finalStatus)
                }
            }
            val next = i + 1
            if (state.mode == GroupMode.RELAY && next in items.indices) {
                if (finalStatus == BroadcastStatus.SKIPPED || items[next].promptText.isBlank()) {
                    items[next] = items[next].copy(promptText = state.prompt)
                }
            }
            finished = next >= items.size
            state.copy(
                broadcastItems = items,
                broadcastIndex = minOf(next, items.size),
                broadcastActive = !finished
            )
        }
        return finished
    }

    fun endBroadcast() = _uiState.update { it.copy(broadcastActive = false) }
}
