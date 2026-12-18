package com.zephyrgraphic.musenexus.ui.rooms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity
import com.zephyrgraphic.musenexus.data.local.GroupMessageEntity
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.repository.GroupRepository
import com.zephyrgraphic.musenexus.engine.AccountRuntimeRegistry
import com.zephyrgraphic.musenexus.engine.AccountRuntimeState
import com.zephyrgraphic.musenexus.engine.GroupOrchestrator
import com.zephyrgraphic.musenexus.engine.OrchestratorRunState
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for Persistent Group Rooms (list + active room + Live WebView Peek).
 */
@HiltViewModel
class GroupRoomsViewModel @Inject constructor(
    private val groupRepository: GroupRepository,
    accountRepository: AccountRepository,
    private val orchestrator: GroupOrchestrator,
    runtimeRegistry: AccountRuntimeRegistry,
    val warmPool: WarmWebViewPool
) : ViewModel() {

    val rooms: StateFlow<List<GroupRoomEntity>> = groupRepository.observeRooms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<AccountEntity>> = accountRepository.getAllAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val orchestratorState: StateFlow<OrchestratorRunState> = orchestrator.state
    val runtimeStates: StateFlow<Map<String, AccountRuntimeState>> = runtimeRegistry.states
    val warmAccountIds: StateFlow<Set<String>> = warmPool.warmAccountIds

    fun observeRoom(roomId: String): Flow<GroupRoomEntity?> = groupRepository.observeRoom(roomId)

    fun observeMembers(roomId: String): Flow<List<GroupMemberEntity>> =
        groupRepository.observeMembers(roomId)

    fun observeMessages(roomId: String): Flow<List<GroupMessageEntity>> =
        groupRepository.observeMessages(roomId)

    fun createRoom(
        name: String,
        mode: RoomMode,
        membersWithRoles: List<Pair<AccountEntity, String?>>,
        maxAutoTurns: Int,
        approvalGateEnabled: Boolean,
        commanderAccountId: String? = null,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val room = groupRepository.createRoom(
                name = name,
                mode = mode,
                members = membersWithRoles,
                maxAutoTurns = maxAutoTurns,
                approvalGateEnabled = approvalGateEnabled,
                commanderAccountId = commanderAccountId
            )
            onCreated(room.id)
        }
    }

    fun deleteRoom(roomId: String) {
        viewModelScope.launch {
            if (orchestrator.state.value.activeRoomId == roomId) {
                orchestrator.stopRun()
            }
            groupRepository.deleteRoom(roomId)
        }
    }

    fun renameRoom(roomId: String, name: String) {
        viewModelScope.launch { groupRepository.renameRoom(roomId, name) }
    }

    fun updateRoomMode(roomId: String, mode: RoomMode) {
        viewModelScope.launch { groupRepository.updateRoomMode(roomId, mode) }
    }

    fun updateRoomCommander(roomId: String, commanderAccountId: String?) {
        viewModelScope.launch { groupRepository.updateRoomCommander(roomId, commanderAccountId) }
    }

    fun updateRoomPolicy(roomId: String, maxAutoTurns: Int, approvalGateEnabled: Boolean) {
        viewModelScope.launch {
            groupRepository.updateRoomPolicy(roomId, maxAutoTurns, approvalGateEnabled)
        }
    }

    fun upsertMember(member: GroupMemberEntity) {
        viewModelScope.launch { groupRepository.upsertMember(member) }
    }

    fun removeMember(roomId: String, accountId: String) {
        viewModelScope.launch { groupRepository.removeMember(roomId, accountId) }
    }

    fun updateMemberRole(roomId: String, accountId: String, rolePrompt: String?) {
        viewModelScope.launch { groupRepository.updateMemberRole(roomId, accountId, rolePrompt) }
    }

    fun toggleMemberMuted(roomId: String, accountId: String, muted: Boolean) {
        viewModelScope.launch { groupRepository.updateMemberMuted(roomId, accountId, muted) }
    }

    fun bindMemberThreadUrl(roomId: String, accountId: String, url: String?) {
        viewModelScope.launch {
            groupRepository.updateMemberThreadUrl(roomId, accountId, url?.trim()?.ifEmpty { null })
            if (url.isNullOrBlank()) {
                groupRepository.updateMemberLastSynced(roomId, accountId, 0L)
            }
        }
    }

    fun clearRoomMessages(roomId: String) {
        viewModelScope.launch { groupRepository.clearMessages(roomId) }
    }

    fun sendUserMessage(roomId: String, text: String, poolMultiLine: Boolean = false) {
        orchestrator.sendUserMessage(roomId, text, poolMultiLine)
    }

    fun continueConversation(roomId: String, extraTurns: Int = 2) {
        orchestrator.continueConversation(roomId, extraTurns)
    }

    fun pauseRun() = orchestrator.pauseRun()
    fun resumeRun() = orchestrator.resumeRun()
    fun stopRun() = orchestrator.stopRun()

    fun approvePendingTurn(editedPrompt: String? = null) =
        orchestrator.approvePendingTurn(editedPrompt)

    fun skipPendingTurn() = orchestrator.skipPendingTurn()

    fun submitManualReply(replyText: String, threadUrl: String? = null) =
        orchestrator.submitManualReply(replyText, threadUrl)

    fun skipManualRecovery() = orchestrator.skipManualRecovery()

    fun grabReplyFromLivePeek(account: AccountEntity, onGrabbed: (String?, String?) -> Unit) {
        viewModelScope.launch {
            val (text, url) = warmPool.grabCurrentReply(account)
            onGrabbed(text, url)
        }
    }
}
