package com.zephyrgraphic.musenexus.ui.messages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.engine.RuntimeStatus
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.components.PulsingStatusDot
import com.zephyrgraphic.musenexus.ui.contacts.AddApiAccountSheet
import com.zephyrgraphic.musenexus.ui.contacts.AddCustomSiteAccountSheet
import com.zephyrgraphic.musenexus.ui.contacts.AddMuseAccountSheet
import com.zephyrgraphic.musenexus.ui.rooms.GroupRoomsViewModel
import com.zephyrgraphic.musenexus.ui.theme.StatusAmber
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusRose
import com.zephyrgraphic.musenexus.ui.theme.StatusSlate
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MessageFilter(val label: String) {
    ALL("Semua"),
    GROUPS("Grup"),
    DIRECT("Chat Langsung")
}

private sealed class HubRow(val sortTs: Long, val key: String) {
    class GroupItem(val room: GroupRoomEntity) : HubRow(room.updatedAt, "room_${room.id}")
    class DirectItem(
        val account: AccountEntity,
        val preview: String,
        ts: Long
    ) : HubRow(ts, "acc_${account.id}")
}

/**
 * Tab 1 — Pesan (WeChat/QQ-inspired Unified Messages Hub on Obsidian Command-Center, v3.0).
 * Merges persistent A2A Group Rooms and Direct AI chats chronologically with top-right `+` quick menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesHubScreen(
    accountViewModel: AccountViewModel,
    groupRoomsViewModel: GroupRoomsViewModel,
    onCreateRoom: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onOpenDirectChat: (AccountEntity) -> Unit,
    onOpenWebView: (AccountEntity) -> Unit,
    onOpenProxyPools: () -> Unit
) {
    val accountState by accountViewModel.uiState.collectAsState()
    val rooms by groupRoomsViewModel.rooms.collectAsState()
    val latestDirects by accountViewModel.latestDirectMessages.collectAsState()
    val runtimeMap by accountViewModel.runtimeStates.collectAsState()
    val orchestratorState by accountViewModel.orchestratorState.collectAsState()

    var filter by remember { mutableStateOf(MessageFilter.ALL) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showAddMuse by remember { mutableStateOf(false) }
    var showAddApi by remember { mutableStateOf(false) }
    var showAddSite by remember { mutableStateOf(false) }
    var roomToDelete by remember { mutableStateOf<GroupRoomEntity?>(null) }

    val latestDirectByAcc = remember(latestDirects) { latestDirects.associateBy { it.accountId } }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val rows = remember(rooms, accountState.accounts, latestDirectByAcc, filter) {
        val list = mutableListOf<HubRow>()
        if (filter == MessageFilter.ALL || filter == MessageFilter.GROUPS) {
            rooms.forEach { list.add(HubRow.GroupItem(it)) }
        }
        if (filter == MessageFilter.ALL || filter == MessageFilter.DIRECT) {
            accountState.accounts.forEach { acc ->
                val dm = latestDirectByAcc[acc.id]
                val preview = dm?.content?.replace('\n', ' ')?.trim()?.take(80)
                    ?: when (acc.parsedProvider()) {
                        ProviderType.OPENAI_API -> "Model: ${acc.apiModel ?: "API"} • Siap chat native"
                        ProviderType.MUSE -> if (acc.lightweightMode) "Ketuk untuk Lightweight Direct Chat" else "Ketuk untuk buka Muse WebView"
                        ProviderType.CUSTOM_SITE -> acc.siteUrl ?: "Situs terisolasi"
                    }
                val ts = maxOf(dm?.createdAt ?: 0L, acc.lastUsedTimestamp)
                list.add(HubRow.DirectItem(acc, preview, ts))
            }
        }
        list.sortedByDescending { it.sortTs }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pesan", fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "v3.0",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showPlusMenu = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Menu cepat")
                        }
                        DropdownMenu(
                            expanded = showPlusMenu,
                            onDismissRequest = { showPlusMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Buat Grup A2A / Commander") },
                                leadingIcon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                                onClick = { showPlusMenu = false; onCreateRoom() }
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah Akun Muse · Meta") },
                                leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                                onClick = { showPlusMenu = false; showAddMuse = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah OpenAI-Compat API") },
                                leadingIcon = { Icon(Icons.Filled.Hub, contentDescription = null) },
                                onClick = { showPlusMenu = false; showAddApi = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah Situs Kustom") },
                                leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null) },
                                onClick = { showPlusMenu = false; showAddSite = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Router Proxy Pool") },
                                leadingIcon = { Icon(Icons.Filled.Router, contentDescription = null) },
                                onClick = { showPlusMenu = false; onOpenProxyPools() }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Active Group Orchestration Banner
            if (orchestratorState.isRunning && orchestratorState.activeRoomId != null) {
                item(key = "live_group_banner") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { orchestratorState.activeRoomId?.let(onOpenRoom) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PulsingStatusDot(color = StatusEmerald, isPulsing = !orchestratorState.isPaused, size = 10.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LIVE: ${orchestratorState.activeRoomName ?: "Grup"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = orchestratorState.statusBanner ?: "Orkestrasi berjalan...",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = {
                                if (orchestratorState.isPaused) accountViewModel.resumeActiveGroup()
                                else accountViewModel.pauseActiveGroup()
                            }) {
                                Icon(
                                    imageVector = if (orchestratorState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = "Jeda/Lanjut"
                                )
                            }
                            IconButton(onClick = { accountViewModel.stopActiveGroup() }) {
                                Icon(Icons.Filled.Stop, contentDescription = "Stop")
                            }
                        }
                    }
                }
            }

            // Filter chips row
            item(key = "filter_chips") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageFilter.entries.forEach { opt ->
                        FilterChip(
                            selected = filter == opt,
                            onClick = { filter = opt },
                            label = { Text(opt.label) }
                        )
                    }
                }
            }

            if (rows.isEmpty()) {
                item(key = "empty_hub") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Belum ada percakapan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Tambahkan akun Muse, OpenAI API, atau Situs Kustom lalu mulai Direct Chat ringan atau buat Ruang Grup A2A.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { showAddMuse = true }) { Text("Tambah Akun") }
                                OutlinedButton(onClick = onCreateRoom) { Text("Buat Grup") }
                            }
                        }
                    }
                }
            } else {
                items(rows, key = { it.key }) { row ->
                    when (row) {
                        is HubRow.GroupItem -> {
                            val room = row.room
                            val isLive = orchestratorState.isRunning && orchestratorState.activeRoomId == room.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenRoom(room.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Groups,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = room.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer
                                            ) {
                                                Text(
                                                    text = room.parsedMode().label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = room.lastMessagePreview ?: "Ketuk untuk mulai orkestrasi grup",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = timeFmt.format(Date(room.updatedAt)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        IconButton(
                                            onClick = { roomToDelete = room },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Hapus grup",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        is HubRow.DirectItem -> {
                            val acc = row.account
                            val rt = runtimeMap[acc.id]
                            val status = rt?.status ?: if (acc.isLoggedIn) RuntimeStatus.ONLINE_IDLE else RuntimeStatus.OFFLINE
                            val dotColor = when (status) {
                                RuntimeStatus.ONLINE_IDLE, RuntimeStatus.STREAMING, RuntimeStatus.IN_GROUP_TURN -> StatusEmerald
                                RuntimeStatus.WARM_LOADING, RuntimeStatus.THINKING, RuntimeStatus.RATE_LIMITED -> StatusAmber
                                RuntimeStatus.SESSION_EXPIRED, RuntimeStatus.ERROR -> StatusRose
                                RuntimeStatus.OFFLINE -> StatusSlate
                            }
                            val isPulsing = status == RuntimeStatus.STREAMING || status == RuntimeStatus.THINKING || status == RuntimeStatus.IN_GROUP_TURN
                            val provider = acc.parsedProvider()
                            val opensNativeChat = provider == ProviderType.OPENAI_API ||
                                (provider == ProviderType.MUSE && acc.lightweightMode)

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (opensNativeChat) onOpenDirectChat(acc) else onOpenWebView(acc)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(contentAlignment = Alignment.BottomEnd) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(accountColorFor(acc.displayName), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = acc.displayName.trim().firstOrNull()?.uppercase() ?: "M",
                                                color = Color.White,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        PulsingStatusDot(color = dotColor, isPulsing = isPulsing, size = 10.dp)
                                    }
                                    Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = acc.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = provider.shortTag,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                            acc.quotaPercent?.let { pct ->
                                                Text(
                                                    text = "$pct%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = when {
                                                        pct >= 40 -> StatusEmerald
                                                        pct >= 15 -> StatusAmber
                                                        else -> StatusRose
                                                    },
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Text(
                                            text = rt?.liveSnippet?.takeIf { isPulsing } ?: row.preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        if (row.sortTs > 0L) {
                                            Text(
                                                text = timeFmt.format(Date(row.sortTs)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = if (opensNativeChat) Icons.Filled.Bolt else Icons.Filled.Language,
                                            contentDescription = if (opensNativeChat) "Lightweight Chat" else "WebView",
                                            modifier = Modifier.size(16.dp),
                                            tint = if (opensNativeChat) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    roomToDelete?.let { room ->
        AlertDialog(
            onDismissRequest = { roomToDelete = null },
            title = { Text("Hapus grup?") },
            text = { Text("Grup \"${room.name}\" beserta seluruh riwayat chat-nya akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    groupRoomsViewModel.deleteRoom(room.id)
                    roomToDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { roomToDelete = null }) { Text("Batal") }
            }
        )
    }
    if (showAddMuse) {
        AddMuseAccountSheet(
            onDismiss = { showAddMuse = false },
            onCreate = { name, role -> accountViewModel.addAccount(name, role) }
        )
    }
    if (showAddApi) {
        AddApiAccountSheet(
            onDismiss = { showAddApi = false },
            onFetchModels = { base, key, cb -> accountViewModel.fetchApiModels(base, key, cb) },
            onCreate = { name, base, key, model, role ->
                accountViewModel.addApiAccount(name, base, key, model, role)
            }
        )
    }
    if (showAddSite) {
        AddCustomSiteAccountSheet(
            onDismiss = { showAddSite = false },
            onCreate = { name, url, role -> accountViewModel.addCustomSiteAccount(name, url, role) }
        )
    }
}
