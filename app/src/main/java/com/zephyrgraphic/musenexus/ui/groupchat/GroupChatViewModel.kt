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

data class BroadcastItem(
    val account: AccountEntity,
    val status: BroadcastStatus = BroadcastStatus.QUEUED,
    val note: String? = null
)

data class GroupChatUiState(
    val selectedIds: Set<String> = emptySet(),
    val prompt: String = "",
    val broadcastItems: List<BroadcastItem> = emptyList(),
    val broadcastIndex: Int = 0,
    val broadcastActive: Boolean = false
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
            state.copy(
                selectedIds = if (accountId in state.selectedIds)
                    state.selectedIds - accountId else state.selectedIds + accountId
            )
        }
    }

    fun setPrompt(prompt: String) = _uiState.update { it.copy(prompt = prompt) }

    fun selectAll(accounts: List<AccountEntity>) =
        _uiState.update { it.copy(selectedIds = accounts.map { a -> a.id }.toSet()) }

    fun clearSelection() = _uiState.update { it.copy(selectedIds = emptySet()) }

    fun startBroadcast(accounts: List<AccountEntity>) {
        val chosen = accounts.filter { it.id in _uiState.value.selectedIds }
        _uiState.update {
            it.copy(
                broadcastItems = chosen.map { acc -> BroadcastItem(acc) },
                broadcastIndex = 0,
                broadcastActive = chosen.isNotEmpty()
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
            if (i in items.indices && items[i].status != BroadcastStatus.SENT) {
                items[i] = items[i].copy(status = finalStatus)
            }
            val next = i + 1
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
