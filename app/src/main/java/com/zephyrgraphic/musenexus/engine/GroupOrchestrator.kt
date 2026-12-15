package com.zephyrgraphic.musenexus.engine

import android.content.Context
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.local.SenderType
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.repository.GroupRepository
import com.zephyrgraphic.musenexus.ui.groupchat.PoolDistributor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

data class PendingApprovalState(
    val roomId: String,
    val accountId: String,
    val accountName: String,
    val composedPrompt: String,
    val turnNumber: Int,
    val maxTurns: Int
)

data class ManualRecoveryState(
    val roomId: String,
    val messageId: Long,
    val accountId: String,
    val accountName: String,
    val reason: String
)

data class OrchestratorRunState(
    val activeRoomId: String? = null,
    val activeRoomName: String? = null,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val currentTurn: Int = 0,
    val maxTurns: Int = 0,
    val activeSpeakerAccountId: String? = null,
    val activeSpeakerName: String? = null,
    val statusBanner: String? = null,
    val pendingApproval: PendingApprovalState? = null,
    val manualRecovery: ManualRecoveryState? = null
)

/**
 * Persistent Multi-Account Group Chat Orchestrator (v2.0).
 * Supports Roundtable A2A, @Mention Routing, Review/Critique, and Broadcast/Pool
 * with Dedicated Muse Thread URLs, Delta-Only Sync, Approval Gate, Proxy-Aware
 * concurrency, and Live WebView Peek manual recovery.
 */
@Singleton
class GroupOrchestrator @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val accountRepository: AccountRepository,
    private val groupRepository: GroupRepository,
    private val warmPool: WarmWebViewPool,
    private val runtimeRegistry: AccountRuntimeRegistry
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private sealed interface GateDecision {
        data class Approve(val editedPrompt: String?) : GateDecision
        data object Skip : GateDecision
        data object Stop : GateDecision
    }

    private sealed interface ManualDecision {
        data class Submit(val replyText: String, val threadUrl: String?) : ManualDecision
        data object Skip : ManualDecision
        data object Stop : ManualDecision
    }

    private var approvalDeferred: CompletableDeferred<GateDecision>? = null
    private var manualDeferred: CompletableDeferred<ManualDecision>? = null

    private val _state = MutableStateFlow(OrchestratorRunState())
    val state: StateFlow<OrchestratorRunState> = _state.asStateFlow()

    /** Entry point when the user sends a new message inside [roomId]. */
    fun sendUserMessage(roomId: String, rawText: String, poolMultiLine: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        activeJob?.cancel()
        approvalDeferred?.cancel()
        manualDeferred?.cancel()

        activeJob = scope.launch {
            val room = groupRepository.getRoomById(roomId) ?: return@launch
            val members = groupRepository.getMembersOnce(roomId).filterNot { it.isMuted }
            val accountsById = accountRepository.getAllAccountsOnce().associateBy { it.id }
            val activeMembers = members.filter { accountsById.containsKey(it.accountId) }

            groupRepository.appendMessage(
                roomId = roomId,
                senderType = SenderType.USER,
                senderAccountId = null,
                senderName = "Haikal",
                content = text,
                status = MessageStatus.DONE,
                turnNumber = 0
            )

            if (activeMembers.isEmpty()) {
                groupRepository.appendMessage(
                    roomId = roomId,
                    senderType = SenderType.SYSTEM,
                    senderAccountId = null,
                    senderName = "Sistem",
                    content = "Tidak ada anggota aktif di grup ini. Tambahkan atau unmute minimal 1 akun.",
                    status = MessageStatus.FAILED
                )
                return@launch
            }

            try {
                when (room.parsedMode()) {
                    RoomMode.ROUNDTABLE -> runRoundtable(room, activeMembers, accountsById)
                    RoomMode.MENTION -> runMentionFlow(room, text, activeMembers, accountsById)
                    RoomMode.REVIEW -> runReviewFlow(room, activeMembers, accountsById)
                    RoomMode.BROADCAST_POOL -> runBroadcastOrPool(room, text, poolMultiLine, activeMembers, accountsById)
                }
            } finally {
                _state.update {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        activeSpeakerAccountId = null,
                        activeSpeakerName = null,
                        pendingApproval = null,
                        manualRecovery = null
                    )
                }
            }
        }
    }

    /** Continue an A2A room for [extraTurns] more rounds without a new user message. */
    fun continueConversation(roomId: String, extraTurns: Int = 2) {
        if (_state.value.isRunning) return
        activeJob = scope.launch {
            val room = groupRepository.getRoomById(roomId) ?: return@launch
            val members = groupRepository.getMembersOnce(roomId).filterNot { it.isMuted }
            val accountsById = accountRepository.getAllAccountsOnce().associateBy { it.id }
            val activeMembers = members.filter { accountsById.containsKey(it.accountId) }
            if (activeMembers.isEmpty()) return@launch
            val tempRoom = room.copy(maxAutoTurns = extraTurns.coerceIn(1, 20))
            try {
                runRoundtable(tempRoom, activeMembers, accountsById)
            } finally {
                _state.update {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        activeSpeakerAccountId = null,
                        activeSpeakerName = null,
                        pendingApproval = null,
                        manualRecovery = null
                    )
                }
            }
        }
    }

    fun pauseRun() {
        _state.update { if (it.isRunning) it.copy(isPaused = true, statusBanner = "Dijeda oleh pengguna") else it }
    }

    fun resumeRun() {
        _state.update { if (it.isRunning) it.copy(isPaused = false, statusBanner = "Melanjutkan giliran…") else it }
    }

    fun stopRun() {
        approvalDeferred?.complete(GateDecision.Stop)
        manualDeferred?.complete(ManualDecision.Stop)
        activeJob?.cancel()
        _state.value = OrchestratorRunState(statusBanner = "Sesi grup dihentikan")
    }

    fun approvePendingTurn(editedPrompt: String? = null) {
        approvalDeferred?.complete(GateDecision.Approve(editedPrompt))
    }

    fun skipPendingTurn() {
        approvalDeferred?.complete(GateDecision.Skip)
    }

    fun submitManualReply(replyText: String, threadUrl: String? = null) {
        manualDeferred?.complete(ManualDecision.Submit(replyText.trim(), threadUrl))
    }

    fun skipManualRecovery() {
        manualDeferred?.complete(ManualDecision.Skip)
    }

    private suspend fun waitIfPaused() {
        while (_state.value.isPaused) {
            delay(250L)
        }
    }

    private suspend fun runRoundtable(
        room: GroupRoomEntity,
        members: List<GroupMemberEntity>,
        accountsById: Map<String, AccountEntity>
    ) {
        val maxTurns = room.maxAutoTurns.coerceIn(1, 20)
        var lastSpeakerId = groupRepository.getMessagesOnce(room.id)
            .lastOrNull { it.parsedSenderType() == SenderType.AGENT }
            ?.senderAccountId

        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = maxTurns,
            statusBanner = "Memulai Roundtable A2A ($maxTurns ronde maks)"
        )

        for (turn in 1..maxTurns) {
            waitIfPaused()
            val freshMembers = groupRepository.getMembersOnce(room.id)
                .filter { !it.isMuted && accountsById.containsKey(it.accountId) }
            val nextMember = OrchestratorPolicy.selectNextRoundtableSpeaker(lastSpeakerId, freshMembers)
                ?: break
            val account = accountsById[nextMember.accountId] ?: continue

            val outcome = runSingleMemberTurn(
                room = room,
                member = nextMember,
                account = account,
                turnNumber = turn,
                maxTurns = maxTurns,
                requireApprovalGate = room.approvalGateEnabled && turn > 1,
                reviewPhaseHint = null
            )
            if (outcome == SingleTurnOutcome.STOPPED) break
            if (outcome == SingleTurnOutcome.STOP_SIGNAL) {
                groupRepository.appendMessage(
                    roomId = room.id,
                    senderType = SenderType.SYSTEM,
                    senderAccountId = null,
                    senderName = "Sistem",
                    content = "${account.displayName} menandai diskusi selesai ([SELESAI]).",
                    status = MessageStatus.DONE,
                    turnNumber = turn
                )
                break
            }
            if (outcome == SingleTurnOutcome.COMPLETED) {
                lastSpeakerId = account.id
            }
            if (turn < maxTurns) delay(Random.nextLong(700L, 1700L))
        }
        notifyRoomFinished(room, accountsById, members)
    }

    private suspend fun runMentionFlow(
        room: GroupRoomEntity,
        triggerText: String,
        members: List<GroupMemberEntity>,
        accountsById: Map<String, AccountEntity>
    ) {
        val maxTurns = room.maxAutoTurns.coerceIn(1, 20)
        val memberAccounts = members.mapNotNull { accountsById[it.accountId] }
        val queue = ArrayDeque<String>()
        val initialTargets = MentionRouter.resolveTargets(triggerText, memberAccounts)
            .ifEmpty { listOf(memberAccounts.first()) }
        initialTargets.forEach { queue.addLast(it.id) }

        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = maxTurns,
            statusBanner = "Menjalankan @Mention Routing"
        )

        var turn = 0
        while (queue.isNotEmpty() && turn < maxTurns) {
            waitIfPaused()
            val targetId = queue.removeFirst()
            val freshMember = groupRepository.getMembersOnce(room.id)
                .firstOrNull { it.accountId == targetId && !it.isMuted } ?: continue
            val account = accountsById[targetId] ?: continue
            turn++

            val outcome = runSingleMemberTurn(
                room = room,
                member = freshMember,
                account = account,
                turnNumber = turn,
                maxTurns = maxTurns,
                requireApprovalGate = room.approvalGateEnabled && turn > 1,
                reviewPhaseHint = null
            )
            if (outcome == SingleTurnOutcome.STOPPED || outcome == SingleTurnOutcome.STOP_SIGNAL) break

            // Check if the agent itself mentioned another agent in its reply -> route automatically!
            if (outcome == SingleTurnOutcome.COMPLETED && turn < maxTurns) {
                val latestMsg = groupRepository.getMessagesOnce(room.id)
                    .lastOrNull { it.senderAccountId == account.id && it.parsedStatus() == MessageStatus.DONE }
                if (latestMsg != null) {
                    val agentMentions = MentionRouter.resolveTargets(
                        text = latestMsg.content,
                        candidates = memberAccounts,
                        excludeAccountId = account.id
                    )
                    agentMentions.forEach { mentioned ->
                        if (mentioned.id !in queue) queue.addLast(mentioned.id)
                    }
                }
            }
        }
        notifyRoomFinished(room, accountsById, members)
    }

    private suspend fun runReviewFlow(
        room: GroupRoomEntity,
        members: List<GroupMemberEntity>,
        accountsById: Map<String, AccountEntity>
    ) {
        val defaultReviewTurns = (members.size + 1).coerceAtLeast(1)
        val maxTurns = minOf(room.maxAutoTurns.coerceIn(1, 20), maxOf(defaultReviewTurns, room.maxAutoTurns))

        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = maxTurns,
            statusBanner = "Memulai Review & Revisi ($maxTurns tahap)"
        )

        for (idx in 0 until maxTurns) {
            waitIfPaused()
            val freshMembers = groupRepository.getMembersOnce(room.id)
                .filter { !it.isMuted && accountsById.containsKey(it.accountId) }
            val (member, phaseHint) = OrchestratorPolicy.selectReviewTurn(idx, freshMembers) ?: break
            val account = accountsById[member.accountId] ?: continue

            val outcome = runSingleMemberTurn(
                room = room,
                member = member,
                account = account,
                turnNumber = idx + 1,
                maxTurns = maxTurns,
                requireApprovalGate = room.approvalGateEnabled && idx > 0,
                reviewPhaseHint = phaseHint
            )
            if (outcome == SingleTurnOutcome.STOPPED || outcome == SingleTurnOutcome.STOP_SIGNAL) break
            if (idx + 1 < maxTurns) delay(Random.nextLong(600L, 1400L))
        }
        notifyRoomFinished(room, accountsById, members)
    }

    private suspend fun runBroadcastOrPool(
        room: GroupRoomEntity,
        userText: String,
        poolMultiLine: Boolean,
        members: List<GroupMemberEntity>,
        accountsById: Map<String, AccountEntity>
    ) {
        val memberAccounts = members.mapNotNull { accountsById[it.accountId] }
        val tasks: List<Pair<GroupMemberEntity, String>> = if (poolMultiLine) {
            val prompts = PoolDistributor.parsePrompts(userText)
            prompts.mapIndexed { i, p -> members[i % members.size] to p }
        } else {
            members.map { it to userText }
        }

        val canParallel = OrchestratorPolicy.canRunInParallel(memberAccounts)
        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = tasks.size,
            statusBanner = if (canParallel) {
                "Broadcast paralel ke ${tasks.size} target (Warm Pool)"
            } else {
                "Broadcast berurutan (proxy berbeda antar akun, anti bocor IP)"
            }
        )

        if (canParallel && !poolMultiLine && tasks.size <= warmPool.maxSlots) {
            coroutineScope {
                tasks.mapIndexed { idx, (member, promptOverride) ->
                    async {
                        val acc = accountsById[member.accountId] ?: return@async
                        runSingleMemberTurn(
                            room = room,
                            member = member,
                            account = acc,
                            turnNumber = idx + 1,
                            maxTurns = tasks.size,
                            requireApprovalGate = false,
                            reviewPhaseHint = null,
                            directPromptOverride = promptOverride,
                            allowInteractiveRecovery = false
                        )
                    }
                }.awaitAll()
            }
        } else {
            tasks.forEachIndexed { idx, (member, promptOverride) ->
                waitIfPaused()
                val freshMember = groupRepository.getMembersOnce(room.id)
                    .firstOrNull { it.accountId == member.accountId } ?: member
                val acc = accountsById[freshMember.accountId] ?: return@forEachIndexed
                val outcome = runSingleMemberTurn(
                    room = room,
                    member = freshMember,
                    account = acc,
                    turnNumber = idx + 1,
                    maxTurns = tasks.size,
                    requireApprovalGate = false,
                    reviewPhaseHint = null,
                    directPromptOverride = if (poolMultiLine) promptOverride else null
                )
                if (outcome == SingleTurnOutcome.STOPPED) return
                if (idx + 1 < tasks.size) delay(Random.nextLong(600L, 1400L))
            }
        }
        notifyRoomFinished(room, accountsById, members)
    }

    private enum class SingleTurnOutcome { COMPLETED, STOP_SIGNAL, SKIPPED, STOPPED }

    private suspend fun runSingleMemberTurn(
        room: GroupRoomEntity,
        member: GroupMemberEntity,
        account: AccountEntity,
        turnNumber: Int,
        maxTurns: Int,
        requireApprovalGate: Boolean,
        reviewPhaseHint: String?,
        directPromptOverride: String? = null,
        allowInteractiveRecovery: Boolean = true
    ): SingleTurnOutcome {
        val allMessages = groupRepository.getMessagesOnce(room.id)
        val deltaMessages = groupRepository.getMessagesAfter(room.id, member.lastSyncedMessageId)
        val latestSeenIdBeforeTurn = allMessages.lastOrNull()?.id ?: member.lastSyncedMessageId

        var composedPrompt = directPromptOverride ?: DeltaContextComposer.composeForTurn(
            roomName = room.name,
            roomMode = room.parsedMode(),
            recipientAccountId = account.id,
            recipientName = account.displayName,
            recipientRole = member.rolePrompt ?: account.defaultRole,
            hasDedicatedThread = !member.threadUrl.isNullOrBlank(),
            deltaMessages = deltaMessages,
            recentWindowMessages = allMessages,
            reviewPhaseHint = reviewPhaseHint
        )

        if (requireApprovalGate) {
            val gate = CompletableDeferred<GateDecision>()
            approvalDeferred = gate
            _state.update {
                it.copy(
                    currentTurn = turnNumber,
                    activeSpeakerAccountId = account.id,
                    activeSpeakerName = account.displayName,
                    statusBanner = "Menunggu persetujuan untuk giliran ${account.displayName}",
                    pendingApproval = PendingApprovalState(
                        roomId = room.id,
                        accountId = account.id,
                        accountName = account.displayName,
                        composedPrompt = composedPrompt,
                        turnNumber = turnNumber,
                        maxTurns = maxTurns
                    )
                )
            }
            val decision = gate.await()
            approvalDeferred = null
            _state.update { it.copy(pendingApproval = null) }
            when (decision) {
                is GateDecision.Approve -> {
                    if (!decision.editedPrompt.isNullOrBlank()) composedPrompt = decision.editedPrompt
                }
                GateDecision.Skip -> return SingleTurnOutcome.SKIPPED
                GateDecision.Stop -> return SingleTurnOutcome.STOPPED
            }
        }

        _state.update {
            it.copy(
                currentTurn = turnNumber,
                activeSpeakerAccountId = account.id,
                activeSpeakerName = account.displayName,
                statusBanner = "Ronde $turnNumber/$maxTurns • ${account.displayName} mengetik…"
            )
        }

        val messageId = groupRepository.appendMessage(
            roomId = room.id,
            senderType = SenderType.AGENT,
            senderAccountId = account.id,
            senderName = account.displayName,
            content = "Menghubungkan ke ${account.displayName}…",
            status = MessageStatus.SENDING,
            turnNumber = turnNumber
        )

        val result = warmPool.executeGroupTurn(
            account = account,
            roomId = room.id,
            roomName = room.name,
            prompt = composedPrompt,
            targetThreadUrl = member.threadUrl,
            onStreamingChunk = { partial ->
                scope.launch {
                    groupRepository.updateMessage(
                        roomId = room.id,
                        messageId = messageId,
                        senderName = account.displayName,
                        content = partial,
                        status = MessageStatus.STREAMING
                    )
                }
            },
            onThreadUrlCaptured = { capturedUrl ->
                if (capturedUrl.isNotBlank() && capturedUrl != member.threadUrl) {
                    scope.launch {
                        groupRepository.updateMemberThreadUrl(room.id, account.id, capturedUrl)
                    }
                }
            }
        )

        return when (result) {
            is TurnDeliveryResult.Replied -> {
                if (!result.threadUrl.isNullOrBlank()) {
                    groupRepository.updateMemberThreadUrl(room.id, account.id, result.threadUrl)
                }
                groupRepository.updateMessage(
                    roomId = room.id,
                    messageId = messageId,
                    senderName = account.displayName,
                    content = result.text,
                    status = MessageStatus.DONE
                )
                groupRepository.updateMemberLastSynced(room.id, account.id, messageId)
                if (DeltaContextComposer.containsStopSignal(result.text)) {
                    SingleTurnOutcome.STOP_SIGNAL
                } else {
                    SingleTurnOutcome.COMPLETED
                }
            }

            is TurnDeliveryResult.RateLimited -> {
                groupRepository.updateMessage(
                    roomId = room.id,
                    messageId = messageId,
                    senderName = account.displayName,
                    content = "⚠ Rate-limit / kuota tercapai: ${result.detail}",
                    status = MessageStatus.FAILED
                )
                accountRepository.updateHealthCheck(account.id, System.currentTimeMillis(), result.detail)
                SingleTurnOutcome.SKIPPED
            }

            is TurnDeliveryResult.NeedsManual -> {
                groupRepository.updateMessage(
                    roomId = room.id,
                    messageId = messageId,
                    senderName = account.displayName,
                    content = result.partialText ?: "⚠ ${result.reason}",
                    status = MessageStatus.NEEDS_MANUAL
                )
                if (!allowInteractiveRecovery) {
                    return SingleTurnOutcome.SKIPPED
                }
                val manualGate = CompletableDeferred<ManualDecision>()
                manualDeferred = manualGate
                _state.update {
                    it.copy(
                        statusBanner = "Perlu bantuan manual untuk ${account.displayName} (buka Live Peek)",
                        manualRecovery = ManualRecoveryState(
                            roomId = room.id,
                            messageId = messageId,
                            accountId = account.id,
                            accountName = account.displayName,
                            reason = result.reason
                        )
                    )
                }
                val decision = manualGate.await()
                manualDeferred = null
                _state.update { it.copy(manualRecovery = null) }
                when (decision) {
                    is ManualDecision.Submit -> {
                        if (!decision.threadUrl.isNullOrBlank()) {
                            groupRepository.updateMemberThreadUrl(room.id, account.id, decision.threadUrl)
                        }
                        groupRepository.updateMessage(
                            roomId = room.id,
                            messageId = messageId,
                            senderName = account.displayName,
                            content = decision.replyText,
                            status = MessageStatus.DONE
                        )
                        groupRepository.updateMemberLastSynced(room.id, account.id, messageId)
                        if (DeltaContextComposer.containsStopSignal(decision.replyText)) {
                            SingleTurnOutcome.STOP_SIGNAL
                        } else {
                            SingleTurnOutcome.COMPLETED
                        }
                    }
                    ManualDecision.Skip -> {
                        groupRepository.updateMemberLastSynced(room.id, account.id, latestSeenIdBeforeTurn)
                        SingleTurnOutcome.SKIPPED
                    }
                    ManualDecision.Stop -> SingleTurnOutcome.STOPPED
                }
            }

            is TurnDeliveryResult.Failed -> {
                groupRepository.updateMessage(
                    roomId = room.id,
                    messageId = messageId,
                    senderName = account.displayName,
                    content = "Gagal: ${result.reason}",
                    status = MessageStatus.FAILED
                )
                SingleTurnOutcome.SKIPPED
            }
        }
    }

    private fun notifyRoomFinished(
        room: GroupRoomEntity,
        accountsById: Map<String, AccountEntity>,
        members: List<GroupMemberEntity>
    ) {
        val enabledNames = members.mapNotNull { accountsById[it.accountId] }
            .filter { it.notifyEnabled }
            .map { it.displayName }
        if (enabledNames.isNotEmpty()) {
            NotificationHelper.notifyGroupRunFinished(
                context = appContext,
                roomName = room.name,
                participants = enabledNames
            )
        }
    }
}
