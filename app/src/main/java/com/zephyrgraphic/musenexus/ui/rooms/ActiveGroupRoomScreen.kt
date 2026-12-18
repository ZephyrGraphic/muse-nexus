package com.zephyrgraphic.musenexus.ui.rooms

import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupMemberEntity
import com.zephyrgraphic.musenexus.data.local.GroupMessageEntity
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.data.local.SenderType
import com.zephyrgraphic.musenexus.engine.ManualRecoveryState
import com.zephyrgraphic.musenexus.engine.PendingApprovalState
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import com.zephyrgraphic.musenexus.engine.WebViewUiCallbacks
import com.zephyrgraphic.musenexus.ui.components.MarkdownMessageText
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor
import kotlinx.coroutines.delay

/**
 * Persistent Multi-Account Group Chat Room Screen (v2.0):
 * - Unified chat bubble timeline (User + multiple Muse accounts streaming live).
 * - Switchable 4 orchestration modes + Approval Gate + Pause/Resume/Stop.
 * - Live WebView Peek / Split-Pane built right inside the room for instant
 *   verification, CAPTCHA solving, or manual send assistance without leaving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveGroupRoomScreen(
    roomId: String,
    viewModel: GroupRoomsViewModel,
    onBack: () -> Unit
) {
    val room by remember(roomId) { viewModel.observeRoom(roomId) }.collectAsState(initial = null)
    val members by remember(roomId) { viewModel.observeMembers(roomId) }.collectAsState(initial = emptyList())
    val messages by remember(roomId) { viewModel.observeMessages(roomId) }.collectAsState(initial = emptyList())
    val allAccounts by viewModel.accounts.collectAsState()
    val runState by viewModel.orchestratorState.collectAsState()

    val accountsById = remember(allAccounts) { allAccounts.associateBy { it.id } }
    val memberAccounts = remember(members, accountsById) {
        members.mapNotNull { m -> accountsById[m.accountId]?.let { m to it } }
    }

    val isThisRoomRunning = runState.isRunning && runState.activeRoomId == roomId
    val pendingApproval = runState.pendingApproval?.takeIf { it.roomId == roomId }
    val manualRecovery = runState.manualRecovery?.takeIf { it.roomId == roomId }

    var inputText by remember { mutableStateOf("") }
    var poolMultiLine by remember { mutableStateOf(false) }
    var showRoomSettings by remember { mutableStateOf(false) }
    var peekOpen by remember { mutableStateOf(false) }
    var peekExpanded by remember { mutableStateOf(false) }
    var peekAccountId by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()

    // Auto-follow the active speaking account in Live Peek when opened
    LaunchedEffect(runState.activeSpeakerAccountId, memberAccounts) {
        val active = runState.activeSpeakerAccountId
        if (active != null && memberAccounts.any { it.second.id == active }) {
            peekAccountId = active
        } else if (peekAccountId == null && memberAccounts.isNotEmpty()) {
            peekAccountId = memberAccounts.first().second.id
        }
    }

    // Auto-scroll to newest message
    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val currentRoom = room
    if (currentRoom == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Memuat ruang grup…")
        }
        return
    }

    val currentMode = currentRoom.parsedMode()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(currentRoom.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${currentMode.label} • ${memberAccounts.count { !it.first.isMuted }}/${memberAccounts.size} aktif",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { peekOpen = !peekOpen }) {
                        Icon(
                            imageVector = if (peekOpen) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = "Live WebView Peek"
                        )
                    }
                    IconButton(onClick = { showRoomSettings = true }) {
                        Icon(Icons.Filled.Tune, contentDescription = "Pengaturan grup")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            // 1. Live Orchestrator Status & Control Bar
            if (isThisRoomRunning) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = runState.statusBanner ?: "Menjalankan orkestrasi…",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 2
                                )
                            }
                            IconButton(onClick = {
                                if (runState.isPaused) viewModel.resumeRun() else viewModel.pauseRun()
                            }) {
                                Icon(
                                    imageVector = if (runState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = if (runState.isPaused) "Lanjutkan" else "Jeda"
                                )
                            }
                            IconButton(onClick = { viewModel.stopRun() }) {
                                Icon(Icons.Filled.Stop, contentDescription = "Hentikan")
                            }
                        }
                        if (runState.maxTurns > 0) {
                            LinearProgressIndicator(
                                progress = {
                                    (runState.currentTurn.toFloat() / runState.maxTurns.coerceAtLeast(1)).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // 2. Live WebView Peek / Split-Pane (Power-User Extra locked in Q7!)
            if (peekOpen && memberAccounts.isNotEmpty()) {
                val peekPair = memberAccounts.firstOrNull { it.second.id == peekAccountId }
                    ?: memberAccounts.first()
                LiveWebViewPeekPane(
                    memberAccounts = memberAccounts,
                    selectedAccount = peekPair.second,
                    selectedMember = peekPair.first,
                    warmPool = viewModel.warmPool,
                    expanded = peekExpanded,
                    onSelectAccount = { peekAccountId = it },
                    onToggleExpand = { peekExpanded = !peekExpanded },
                    onClose = { peekOpen = false }
                )
            }

            // 3. Step Approval Gate Card (when enabled & waiting for approval)
            pendingApproval?.let { pending ->
                ApprovalGateBanner(
                    pending = pending,
                    onApprove = { edited -> viewModel.approvePendingTurn(edited) },
                    onSkip = { viewModel.skipPendingTurn() },
                    onStop = { viewModel.stopRun() }
                )
            }

            // 4. Manual Recovery Card (when injection/extraction needs user assist via Live Peek)
            manualRecovery?.let { recovery ->
                val recoveryAcc = accountsById[recovery.accountId]
                ManualRecoveryBanner(
                    recovery = recovery,
                    onOpenPeek = {
                        peekAccountId = recovery.accountId
                        peekOpen = true
                    },
                    onGrabFromPeek = { onText ->
                        if (recoveryAcc != null) {
                            viewModel.grabReplyFromLivePeek(recoveryAcc) { grabbed, url ->
                                onText(grabbed, url)
                            }
                        }
                    },
                    onSubmit = { text, url -> viewModel.submitManualReply(text, url) },
                    onSkip = { viewModel.skipManualRecovery() }
                )
            }

            // 5. Unified Group Chat Bubble Timeline
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item(key = "empty_chat") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Ruang \"${currentRoom.name}\" siap!", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Mode aktif: ${currentMode.label} — ${currentMode.shortDesc}.\n" +
                                        "Anggota: ${memberAccounts.joinToString(", ") { it.second.displayName }}.\n" +
                                        "Ketik pesan pertama untuk mulai percakapan antar akun Muse. Ketuk ikon mata di kanan atas kapan saja untuk membuka Live WebView Peek.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        onPeekSender = { accId ->
                            peekAccountId = accId
                            peekOpen = true
                        }
                    )
                }
            }

            HorizontalDivider()

            // 6. Quick Actions & @Mention Bar + Message Composer (root handles ime + nav insets)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (currentMode == RoomMode.BROADCAST_POOL) {
                        item(key = "pool_toggle") {
                            FilterChip(
                                selected = poolMultiLine,
                                onClick = { poolMultiLine = !poolMultiLine },
                                label = { Text("Pool (1 baris = 1 prompt)") }
                            )
                        }
                    }
                    if (!isThisRoomRunning && messages.isNotEmpty() &&
                        (currentMode == RoomMode.ROUNDTABLE || currentMode == RoomMode.REVIEW)
                    ) {
                        item(key = "continue_2") {
                            AssistChip(
                                onClick = { viewModel.continueConversation(roomId, extraTurns = 2) },
                                label = { Text("+2 Ronde Lanjut") }
                            )
                        }
                    }
                    item(key = "mention_all") {
                        AssistChip(
                            onClick = { inputText = "${inputText.trimEnd()} @all ".trimStart() },
                            label = { Text("@all") }
                        )
                    }
                    items(memberAccounts, key = { "chip_${it.second.id}" }) { (_, acc) ->
                        AssistChip(
                            onClick = {
                                inputText = "${inputText.trimEnd()} @${acc.displayName} ".trimStart()
                            },
                            label = { Text("@${acc.displayName}") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                when {
                                    currentMode == RoomMode.BROADCAST_POOL && poolMultiLine ->
                                        "Tulis 1 prompt per baris untuk dibagi ke agen…"
                                    currentMode == RoomMode.MENTION ->
                                        "Ketik pesan atau @NamaAkun…"
                                    else -> "Kirim topik ke ${currentRoom.name}…"
                                }
                            )
                        },
                        maxLines = 4,
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            val payload = inputText.trim()
                            if (payload.isNotEmpty()) {
                                inputText = ""
                                viewModel.sendUserMessage(
                                    roomId = roomId,
                                    text = payload,
                                    poolMultiLine = currentMode == RoomMode.BROADCAST_POOL && poolMultiLine
                                )
                            }
                        },
                        enabled = inputText.isNotBlank()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim pesan")
                    }
                }
            }
        }
    }

    if (showRoomSettings) {
        RoomSettingsDialog(
            room = currentRoom,
            members = members,
            allAccounts = allAccounts,
            onDismiss = { showRoomSettings = false },
            onUpdateMode = { viewModel.updateRoomMode(roomId, it) },
            onUpdateCommander = { viewModel.updateRoomCommander(roomId, it) },
            onUpdatePolicy = { maxT, gate -> viewModel.updateRoomPolicy(roomId, maxT, gate) },
            onToggleMember = { account, included ->
                if (included) {
                    viewModel.upsertMember(
                        GroupMemberEntity(
                            roomId = roomId,
                            accountId = account.id,
                            orderIndex = members.size,
                            rolePrompt = account.defaultRole
                        )
                    )
                } else {
                    viewModel.removeMember(roomId, account.id)
                }
            },
            onUpdateMemberRole = { accId, role -> viewModel.updateMemberRole(roomId, accId, role) },
            onToggleMuted = { accId, muted -> viewModel.toggleMemberMuted(roomId, accId, muted) },
            onResetThread = { accId -> viewModel.bindMemberThreadUrl(roomId, accId, null) },
            onClearMessages = { viewModel.clearRoomMessages(roomId) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveWebViewPeekPane(
    memberAccounts: List<Pair<GroupMemberEntity, AccountEntity>>,
    selectedAccount: AccountEntity,
    selectedMember: GroupMemberEntity,
    warmPool: WarmWebViewPool,
    expanded: Boolean,
    onSelectAccount: (String) -> Unit,
    onToggleExpand: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }

    val callbacks = remember(selectedAccount.id) {
        object : WebViewUiCallbacks {}
    }

    LaunchedEffect(selectedAccount.id, containerRef) {
        val frame = containerRef ?: return@LaunchedEffect
        warmPool.attachToContainer(
            account = selectedAccount,
            container = frame,
            activityContext = context,
            callbacks = callbacks,
            targetUrl = selectedMember.threadUrl ?: selectedAccount.lastUrl
        )
    }

    DisposableEffect(selectedAccount.id) {
        onDispose {
            warmPool.detachFromContainer(selectedAccount.id, containerRef)
        }
    }

    Surface(
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(memberAccounts, key = { "peek_${it.second.id}" }) { (_, acc) ->
                        FilterChip(
                            selected = acc.id == selectedAccount.id,
                            onClick = { onSelectAccount(acc.id) },
                            label = { Text(acc.displayName, maxLines = 1) }
                        )
                    }
                }
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "Ubah tinggi peek"
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Tutup Live Peek")
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (expanded) 430.dp else 260.dp)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> FrameLayout(ctx).also { containerRef = it } },
                    update = { frame -> if (containerRef != frame) containerRef = frame }
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: GroupMessageEntity,
    onPeekSender: (String) -> Unit
) {
    val senderType = message.parsedSenderType()
    val status = message.parsedStatus()

    if (senderType == SenderType.SYSTEM) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        return
    }

    val isUser = senderType == SenderType.USER
    val containerColor = when {
        status == MessageStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        status == MessageStatus.NEEDS_MANUAL -> MaterialTheme.colorScheme.tertiaryContainer
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(accountColorFor(message.senderName), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message.senderName.trim().firstOrNull()?.uppercase() ?: "M",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Spacer(Modifier.width(8.dp))
        }

        Surface(
            shape = RoundedCornerShape(
                topStart = if (isUser) 16.dp else 4.dp,
                topEnd = if (isUser) 4.dp else 16.dp,
                bottomStart = 16.dp,
                bottomEnd = 16.dp
            ),
            color = containerColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            val clipboard = LocalClipboardManager.current
            var copiedMsg by remember(message.id) { mutableStateOf(false) }
            LaunchedEffect(copiedMsg) {
                if (copiedMsg) {
                    delay(1_600L)
                    copiedMsg = false
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (message.turnNumber > 0) {
                        Text(
                            text = "Ronde #${message.turnNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (status == MessageStatus.SENDING || status == MessageStatus.STREAMING) {
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
                    }
                    Spacer(Modifier.weight(1f, fill = false))
                    if (status == MessageStatus.DONE && message.content.isNotBlank()) {
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(message.content))
                                copiedMsg = true
                            },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = if (copiedMsg) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = "Salin pesan",
                                tint = if (copiedMsg) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                MarkdownMessageText(text = message.content)
                if (!isUser && message.senderAccountId != null &&
                    (status == MessageStatus.NEEDS_MANUAL || status == MessageStatus.STREAMING)
                ) {
                    TextButton(
                        onClick = { onPeekSender(message.senderAccountId) },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("Intip Live WebView", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalGateBanner(
    pending: PendingApprovalState,
    onApprove: (String?) -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit
) {
    var draftPrompt by remember(pending.turnNumber, pending.accountId) {
        mutableStateOf(pending.composedPrompt)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth().padding(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Approval Gate • Ronde ${pending.turnNumber}/${pending.maxTurns} -> ${pending.accountName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = draftPrompt,
                onValueChange = { draftPrompt = it },
                label = { Text("Prompt delta yang akan dikirim") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onApprove(draftPrompt) }, modifier = Modifier.weight(1f)) {
                    Text("Kirim")
                }
                OutlinedButton(onClick = onSkip) { Text("Lewati") }
                TextButton(onClick = onStop) { Text("Stop") }
            }
        }
    }
}

@Composable
private fun ManualRecoveryBanner(
    recovery: ManualRecoveryState,
    onOpenPeek: () -> Unit,
    onGrabFromPeek: ((String?, String?) -> Unit) -> Unit,
    onSubmit: (String, String?) -> Unit,
    onSkip: () -> Unit
) {
    var replyDraft by remember(recovery.messageId) { mutableStateOf("") }
    var capturedUrl by remember(recovery.messageId) { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Bantuan Manual — ${recovery.accountName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(recovery.reason, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenPeek, modifier = Modifier.weight(1f)) {
                    Text("Buka Live Peek")
                }
                OutlinedButton(
                    onClick = {
                        onGrabFromPeek { text, url ->
                            if (!text.isNullOrBlank()) replyDraft = text
                            capturedUrl = url
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Ambil dari Peek") }
            }
            OutlinedTextField(
                value = replyDraft,
                onValueChange = { replyDraft = it },
                label = { Text("Balasan ${recovery.accountName}") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSubmit(replyDraft, capturedUrl) },
                    enabled = replyDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("Simpan & Lanjut") }
                TextButton(onClick = onSkip) { Text("Lewati") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoomSettingsDialog(
    room: GroupRoomEntity,
    members: List<GroupMemberEntity>,
    allAccounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onUpdateMode: (RoomMode) -> Unit,
    onUpdateCommander: (String?) -> Unit,
    onUpdatePolicy: (Int, Boolean) -> Unit,
    onToggleMember: (AccountEntity, Boolean) -> Unit,
    onUpdateMemberRole: (String, String?) -> Unit,
    onToggleMuted: (String, Boolean) -> Unit,
    onResetThread: (String) -> Unit,
    onClearMessages: () -> Unit
) {
    var maxTurns by remember(room.maxAutoTurns) { mutableIntStateOf(room.maxAutoTurns) }
    var approvalGate by remember(room.approvalGateEnabled) { mutableStateOf(room.approvalGateEnabled) }
    val memberById = remember(members) { members.associateBy { it.accountId } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Pengaturan — ${room.name}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("Selesai") }
                }
            }
            item {
                Text("Mode Orkestrasi", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoomMode.entries.forEach { opt ->
                        FilterChip(
                            selected = room.parsedMode() == opt,
                            onClick = { onUpdateMode(opt) },
                            label = { Text("${opt.label} — ${opt.shortDesc}") }
                        )
                    }
                }
            }
            if (room.parsedMode() == RoomMode.COMMANDER && members.isNotEmpty()) {
                item {
                    val byId = allAccounts.associateBy { it.id }
                    val activeCmd = room.commanderAccountId ?: members.first().accountId
                    Text("Komandan Orkestrasi", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        members.forEach { m ->
                            val acc = byId[m.accountId] ?: return@forEach
                            FilterChip(
                                selected = activeCmd == acc.id,
                                onClick = { onUpdateCommander(acc.id) },
                                label = { Text(acc.displayName) }
                            )
                        }
                    }
                }
            }
            item {
                Text("Batas Ronde Otomatis: $maxTurns", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 6, 10, 15).forEach { count ->
                        FilterChip(
                            selected = maxTurns == count,
                            onClick = {
                                maxTurns = count
                                onUpdatePolicy(count, approvalGate)
                            },
                            label = { Text("$count") }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Approval Gate antar giliran", modifier = Modifier.weight(1f))
                    Switch(
                        checked = approvalGate,
                        onCheckedChange = {
                            approvalGate = it
                            onUpdatePolicy(maxTurns, it)
                        }
                    )
                }
            }
            item {
                HorizontalDivider()
                Text("Anggota & Thread Khusus Room", style = MaterialTheme.typography.labelLarge)
            }
            items(allAccounts, key = { it.id }) { acc ->
                val member = memberById[acc.id]
                val included = member != null
                var roleDraft by remember(acc.id, member?.rolePrompt) {
                    mutableStateOf(member?.rolePrompt ?: "")
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = included,
                            onCheckedChange = { onToggleMember(acc, it) }
                        )
                        Text(acc.displayName, modifier = Modifier.weight(1f))
                        if (member != null) {
                            TextButton(onClick = { onToggleMuted(acc.id, !member.isMuted) }) {
                                Text(if (member.isMuted) "Unmute" else "Mute")
                            }
                        }
                    }
                    if (member != null) {
                        OutlinedTextField(
                            value = roleDraft,
                            onValueChange = {
                                roleDraft = it
                                onUpdateMemberRole(acc.id, it)
                            },
                            label = { Text("Peran di grup") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(start = 36.dp)
                        )
                        if (!member.threadUrl.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 36.dp)
                            ) {
                                Text(
                                    text = "Thread: ${member.threadUrl}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onResetThread(acc.id) }) { Text("Reset") }
                            }
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
                OutlinedButton(
                    onClick = { onClearMessages(); onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Bersihkan Riwayat Chat Room") }
            }
        }
    }
}
