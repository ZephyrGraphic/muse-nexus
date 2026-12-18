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
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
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
    private val proxyPoolRepository: ProxyPoolRepository,
    private val settingsStore: SettingsStore,
    private val unifiedExecutor: UnifiedAccountExecutor,
    private val warmPool: WarmWebViewPool,
    private val runtimeRegistry: AccountRuntimeRegistry
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var activeJob: Job? = null
    // Generasi run: finally/catch run lama yang baru saja dibatalkan tidak
    // boleh mereset state milik run baru yang menggantikannya.
    private val runGeneration = AtomicInteger(0)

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

        val generation = runGeneration.incrementAndGet()
        val previousJob = activeJob
        previousJob?.cancel()
        approvalDeferred?.cancel()
        manualDeferred?.cancel()

        activeJob = scope.launch {
            // Tunggu run lama benar-benar selesai unwind sebelum mulai, agar
            // dua run tidak menulis DB/state bersamaan.
            previousJob?.join()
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
                    RoomMode.COMMANDER -> runCommanderFlow(room, text, activeMembers, accountsById)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Jangan crash app karena exception DB/executor di tengah run.
                if (runGeneration.get() == generation) {
                    _state.update { it.copy(statusBanner = "Run berhenti karena error: ${e.message ?: e.javaClass.simpleName}") }
                }
            } finally {
                if (runGeneration.get() == generation) {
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
    }

    /** Continue an A2A room for [extraTurns] more rounds without a new user message. */
    fun continueConversation(roomId: String, extraTurns: Int = 2) {
        if (_state.value.isRunning || activeJob?.isActive == true) return
        val generation = runGeneration.incrementAndGet()
        activeJob = scope.launch {
            val room = groupRepository.getRoomById(roomId) ?: return@launch
            val members = groupRepository.getMembersOnce(roomId).filterNot { it.isMuted }
            val accountsById = accountRepository.getAllAccountsOnce().associateBy { it.id }
            val activeMembers = members.filter { accountsById.containsKey(it.accountId) }
            if (activeMembers.isEmpty()) return@launch
            val tempRoom = room.copy(maxAutoTurns = extraTurns.coerceIn(1, 20))
            try {
                runRoundtable(tempRoom, activeMembers, accountsById)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (runGeneration.get() == generation) {
                    _state.update { it.copy(statusBanner = "Run berhenti karena error: ${e.message ?: e.javaClass.simpleName}") }
                }
            } finally {
                if (runGeneration.get() == generation) {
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
    }

    fun pauseRun() {
        _state.update { if (it.isRunning) it.copy(isPaused = true, statusBanner = "Dijeda oleh pengguna") else it }
    }

    fun resumeRun() {
        _state.update { if (it.isRunning) it.copy(isPaused = false, statusBanner = "Melanjutkan giliran…") else it }
    }

    fun stopRun() {
        runGeneration.incrementAndGet()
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
            if (outcome.status == SingleTurnOutcome.STOPPED) break
            if (outcome.status == SingleTurnOutcome.STOP_SIGNAL) {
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
            if (outcome.status == SingleTurnOutcome.COMPLETED) {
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
            if (outcome.status == SingleTurnOutcome.STOPPED || outcome.status == SingleTurnOutcome.STOP_SIGNAL) break

            // Check if the agent itself mentioned another agent in its reply -> route automatically!
            if (outcome.status == SingleTurnOutcome.COMPLETED && turn < maxTurns) {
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
            if (outcome.status == SingleTurnOutcome.STOPPED || outcome.status == SingleTurnOutcome.STOP_SIGNAL) break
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

        val poolsById = proxyPoolRepository.getPoolsMapOnce()
        val canParallel = OrchestratorPolicy.canRunInParallel(
            accounts = memberAccounts,
            protocolAccelEnabled = settingsStore.protocolAccelEnabled.value,
            poolsById = poolsById
        )
        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = tasks.size,
            statusBanner = if (canParallel) {
                "Broadcast paralel ke ${tasks.size} target (Native / Warm Pool)"
            } else {
                "Broadcast berurutan (proxy WebView berbeda antar akun, anti bocor IP)"
            }
        )

        if (canParallel && !poolMultiLine && tasks.size <= maxOf(warmPool.maxSlots, 6)) {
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
                if (outcome.status == SingleTurnOutcome.STOPPED) return
                if (idx + 1 < tasks.size) delay(Random.nextLong(600L, 1400L))
            }
        }
        notifyRoomFinished(room, accountsById, members)
    }

    /**
     * Mode ke-5 (v3.0): Commander Dispatch (ported from MAAM `group_orchestrator.rs`).
     * Commander breaks the goal into subtasks -> workers execute in parallel when safe ->
     * Commander synthesizes final answer across 1–3 rounds.
     */
    private suspend fun runCommanderFlow(
        room: GroupRoomEntity,
        userGoal: String,
        members: List<GroupMemberEntity>,
        accountsById: Map<String, AccountEntity>
    ) {
        val commanderMember = members.firstOrNull { it.accountId == room.commanderAccountId }
            ?: members.first()
        val commanderAcc = accountsById[commanderMember.accountId] ?: return
        val workerMembers = members.filter { it.accountId != commanderMember.accountId }

        if (workerMembers.isEmpty()) {
            _state.value = OrchestratorRunState(
                activeRoomId = room.id,
                activeRoomName = room.name,
                isRunning = true,
                currentTurn = 1,
                maxTurns = 1,
                statusBanner = "Komandan ${commanderAcc.displayName} menjawab langsung..."
            )
            runSingleMemberTurn(
                room = room,
                member = commanderMember,
                account = commanderAcc,
                turnNumber = 1,
                maxTurns = 1,
                requireApprovalGate = false,
                reviewPhaseHint = null,
                directPromptOverride = userGoal
            )
            notifyRoomFinished(room, accountsById, members)
            return
        }

        val workers = workerMembers.mapIndexedNotNull { idx, member ->
            val acc = accountsById[member.accountId] ?: return@mapIndexedNotNull null
            CommanderWorker(
                accountId = acc.id,
                slot = CommanderPlanner.slotLabel(idx),
                displayName = acc.displayName,
                providerTag = acc.parsedProvider().shortTag,
                role = member.rolePrompt ?: acc.defaultRole
            )
        }
        val memberByAccountId = workerMembers.associateBy { it.accountId }
        val workerByAccountId = workers.associateBy { it.accountId }
        val poolsById = proxyPoolRepository.getPoolsMapOnce()
        val maxRounds = room.maxAutoTurns.coerceIn(1, 3)

        _state.value = OrchestratorRunState(
            activeRoomId = room.id,
            activeRoomName = room.name,
            isRunning = true,
            currentTurn = 0,
            maxTurns = maxRounds,
            statusBanner = "Komandan ${commanderAcc.displayName} menyusun rencana tugas..."
        )

        var commanderPrompt = CommanderPlanner.buildCommanderInstruction(
            round = 1,
            maxRounds = maxRounds,
            userGoal = userGoal,
            workers = workers
        )

        for (round in 1..maxRounds) {
            waitIfPaused()
            val cmdOutcome = runSingleMemberTurn(
                room = room,
                member = commanderMember,
                account = commanderAcc,
                turnNumber = round,
                maxTurns = maxRounds,
                requireApprovalGate = room.approvalGateEnabled && round > 1,
                reviewPhaseHint = "Komandan Ronde $round/$maxRounds",
                directPromptOverride = commanderPrompt
            )
            if (cmdOutcome.status == SingleTurnOutcome.STOPPED) break
            val cmdReply = cmdOutcome.replyText.orEmpty()
            val plan = CommanderPlanner.parseCommanderPlan(cmdReply, workers, commanderAcc.id)

            when (plan) {
                is CommanderPlan.FinalAnswer -> break
                is CommanderPlan.Dispatch -> {
                    val dispatchDigest = buildString {
                        append("Komandan ${commanderAcc.displayName} membagi ${plan.tasks.size} tugas (Ronde $round/$maxRounds):\n")
                        plan.tasks.forEach { t ->
                            append("- @${t.targetDisplayName} [Slot ${t.targetSlot}]: ${t.instruction.replace('\n', ' ').take(90)}\n")
                        }
                    }.trim()
                    groupRepository.appendMessage(
                        roomId = room.id,
                        senderType = SenderType.SYSTEM,
                        senderAccountId = null,
                        senderName = "Commander",
                        content = dispatchDigest,
                        status = MessageStatus.DONE,
                        turnNumber = round
                    )

                    val assignedAccounts = plan.tasks.mapNotNull { accountsById[it.targetAccountId] }
                    val canParallel = OrchestratorPolicy.canRunInParallel(
                        accounts = assignedAccounts,
                        protocolAccelEnabled = settingsStore.protocolAccelEnabled.value,
                        poolsById = poolsById
                    )
                    _state.update {
                        it.copy(
                            statusBanner = if (canParallel) {
                                "Ronde $round/$maxRounds • ${plan.tasks.size} worker eksekusi paralel..."
                            } else {
                                "Ronde $round/$maxRounds • ${plan.tasks.size} worker eksekusi berurutan..."
                            }
                        )
                    }

                    val workerResults: List<Triple<CommanderWorker, String?, String?>> = if (canParallel) {
                        coroutineScope {
                            plan.tasks.map { dispatch ->
                                async {
                                    val w = workerByAccountId[dispatch.targetAccountId] ?: return@async null
                                    val m = memberByAccountId[dispatch.targetAccountId] ?: return@async null
                                    val acc = accountsById[dispatch.targetAccountId] ?: return@async null
                                    val prompt = CommanderPlanner.buildWorkerInstruction(
                                        commanderName = commanderAcc.displayName,
                                        userGoal = userGoal,
                                        subtask = dispatch.instruction,
                                        workerRole = w.role
                                    )
                                    val res = runSingleMemberTurn(
                                        room = room,
                                        member = m,
                                        account = acc,
                                        turnNumber = round,
                                        maxTurns = maxRounds,
                                        requireApprovalGate = false,
                                        reviewPhaseHint = null,
                                        directPromptOverride = prompt,
                                        allowInteractiveRecovery = false
                                    )
                                    Triple(w, res.replyText, res.errorReason)
                                }
                            }.awaitAll().filterNotNull()
                        }
                    } else {
                        val list = mutableListOf<Triple<CommanderWorker, String?, String?>>()
                        for (dispatch in plan.tasks) {
                            waitIfPaused()
                            val w = workerByAccountId[dispatch.targetAccountId] ?: continue
                            val m = memberByAccountId[dispatch.targetAccountId] ?: continue
                            val acc = accountsById[dispatch.targetAccountId] ?: continue
                            val prompt = CommanderPlanner.buildWorkerInstruction(
                                commanderName = commanderAcc.displayName,
                                userGoal = userGoal,
                                subtask = dispatch.instruction,
                                workerRole = w.role
                            )
                            val res = runSingleMemberTurn(
                                room = room,
                                member = m,
                                account = acc,
                                turnNumber = round,
                                maxTurns = maxRounds,
                                requireApprovalGate = false,
                                reviewPhaseHint = null,
                                directPromptOverride = prompt
                            )
                            if (res.status == SingleTurnOutcome.STOPPED) break
                            list.add(Triple(w, res.replyText, res.errorReason))
                        }
                        list
                    }

                    commanderPrompt = CommanderPlanner.buildSynthesisInstruction(
                        round = round,
                        maxRounds = maxRounds,
                        userGoal = userGoal,
                        results = workerResults
                    )

                    if (round == maxRounds) {
                        waitIfPaused()
                        _state.update {
                            it.copy(statusBanner = "Komandan ${commanderAcc.displayName} menyusun sintesis akhir...")
                        }
                        runSingleMemberTurn(
                            room = room,
                            member = commanderMember,
                            account = commanderAcc,
                            turnNumber = round,
                            maxTurns = maxRounds,
                            requireApprovalGate = false,
                            reviewPhaseHint = "Sintesis Final",
                            directPromptOverride = commanderPrompt
                        )
                    }
                }
            }
        }
        notifyRoomFinished(room, accountsById, members)
    }

    private enum class SingleTurnOutcome { COMPLETED, STOP_SIGNAL, SKIPPED, STOPPED }

    private data class TurnExecutionResult(
        val status: SingleTurnOutcome,
        val replyText: String? = null,
        val errorReason: String? = null
    )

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
    ): TurnExecutionResult {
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
            // Timeout agar run tidak macet selamanya bila prompt persetujuan
            // diabaikan/ditutup; diperlakukan sebagai Skip.
            val decision = try {
                withTimeoutOrNull(10 * 60_000L) { gate.await() } ?: GateDecision.Skip
            } finally {
                if (approvalDeferred === gate) approvalDeferred = null
            }
            _state.update { it.copy(pendingApproval = null) }
            when (decision) {
                is GateDecision.Approve -> {
                    if (!decision.editedPrompt.isNullOrBlank()) composedPrompt = decision.editedPrompt
                }
                GateDecision.Skip -> return TurnExecutionResult(SingleTurnOutcome.SKIPPED, errorReason = "Dilewati")
                GateDecision.Stop -> return TurnExecutionResult(SingleTurnOutcome.STOPPED, errorReason = "Dihentikan")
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

        val result = unifiedExecutor.executeGroupTurn(
            account = account,
            roomId = room.id,
            roomName = room.name,
            prompt = composedPrompt,
            targetThreadUrl = member.threadUrl,
            systemPrompt = member.rolePrompt ?: account.defaultRole,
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
                val st = if (DeltaContextComposer.containsStopSignal(result.text)) {
                    SingleTurnOutcome.STOP_SIGNAL
                } else {
                    SingleTurnOutcome.COMPLETED
                }
                TurnExecutionResult(st, replyText = result.text)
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
                TurnExecutionResult(SingleTurnOutcome.SKIPPED, errorReason = result.detail)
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
                    return TurnExecutionResult(SingleTurnOutcome.SKIPPED, errorReason = result.reason)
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
                val decision = try {
                    withTimeoutOrNull(15 * 60_000L) { manualGate.await() } ?: ManualDecision.Skip
                } finally {
                    if (manualDeferred === manualGate) manualDeferred = null
                }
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
                        val st = if (DeltaContextComposer.containsStopSignal(decision.replyText)) {
                            SingleTurnOutcome.STOP_SIGNAL
                        } else {
                            SingleTurnOutcome.COMPLETED
                        }
                        TurnExecutionResult(st, replyText = decision.replyText)
                    }
                    ManualDecision.Skip -> {
                        groupRepository.updateMemberLastSynced(room.id, account.id, latestSeenIdBeforeTurn)
                        TurnExecutionResult(SingleTurnOutcome.SKIPPED, errorReason = result.reason)
                    }
                    ManualDecision.Stop -> TurnExecutionResult(SingleTurnOutcome.STOPPED, errorReason = "Dihentikan")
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
                TurnExecutionResult(SingleTurnOutcome.SKIPPED, errorReason = result.reason)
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
