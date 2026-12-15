package com.zephyrgraphic.musenexus.ui.rooms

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.zephyrgraphic.musenexus.data.local.RoomMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tab 2 — Persistent Multi-Account Group Chat Rooms list (v2.0).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupRoomsListScreen(
    viewModel: GroupRoomsViewModel,
    onOpenRoom: (String) -> Unit
) {
    val rooms by viewModel.rooms.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val runState by viewModel.orchestratorState.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var roomToDelete by remember { mutableStateOf<GroupRoomEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Grup Chat A2A")
                        Text(
                            text = "${rooms.size} ruang persisten",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Buat Grup") }
            )
        }
    ) { padding ->
        if (rooms.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier.size(84.dp).background(
                        MaterialTheme.colorScheme.primaryContainer, CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    "Belum ada ruang grup",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    "Buat ruang grup agar 2 atau lebih akun Muse.ai dapat saling berkomunikasi, berdiskusi, saling mereview, dan berbagi konteks secara otomatis.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                )
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = accounts.isNotEmpty()
                ) {
                    Text(if (accounts.isEmpty()) "Tambah Akun Dulu di Dashboard" else "Buat Ruang Grup Pertama")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(rooms, key = { it.id }) { room ->
                    val isLive = runState.isRunning && runState.activeRoomId == room.id
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenRoom(room.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp).background(
                                    if (isLive) Color(0xFFEF6C00) else MaterialTheme.colorScheme.primaryContainer,
                                    CircleShape
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Forum,
                                    contentDescription = null,
                                    tint = if (isLive) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f).padding(start = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = room.name,
                                        style = MaterialTheme.typography.titleMedium,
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
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isLive) {
                                        "⚡ ${runState.statusBanner ?: "Sedang berjalan…"}"
                                    } else {
                                        room.lastMessagePreview ?: "Belum ada percakapan — ketuk untuk mulai"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isLive) Color(0xFFEF6C00) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Maks ${room.maxAutoTurns} ronde" +
                                        (if (room.approvalGateEnabled) " • Approval Gate" else "") +
                                        " • ${formatRoomTime(room.updatedAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { roomToDelete = room }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus grup")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateGroupRoomDialog(
            accounts = accounts,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, mode, selected, maxTurns, approval ->
                viewModel.createRoom(
                    name = name,
                    mode = mode,
                    membersWithRoles = selected,
                    maxAutoTurns = maxTurns,
                    approvalGateEnabled = approval
                ) { roomId ->
                    showCreateDialog = false
                    onOpenRoom(roomId)
                }
            }
        )
    }

    roomToDelete?.let { room ->
        AlertDialog(
            onDismissRequest = { roomToDelete = null },
            title = { Text("Hapus ruang grup?") },
            text = { Text("Riwayat percakapan lokal di \"${room.name}\" akan dihapus. Sesi akun Muse tidak terpengaruh.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteRoom(room.id)
                    roomToDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { roomToDelete = null }) { Text("Batal") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateGroupRoomDialog(
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onCreate: (String, RoomMode, List<Pair<AccountEntity, String?>>, Int, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(RoomMode.ROUNDTABLE) }
    var maxTurns by remember { mutableIntStateOf(4) }
    var approvalGate by remember { mutableStateOf(false) }
    val orderedIds = remember { mutableStateListOf<String>() }
    val roleByAccountId = remember {
        mutableStateMapOf<String, String>().apply {
            accounts.forEach { acc -> acc.defaultRole?.let { put(acc.id, it) } }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buat Ruang Grup Baru") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama grup (mis. Diskusi Riset)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mode Orkestrasi", style = MaterialTheme.typography.labelLarge)
                        RoomMode.entries.forEach { option ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (mode == option) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().clickable { mode = option }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(option.label, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        option.shortDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Batas Ronde Otomatis: $maxTurns giliran", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 4, 6, 10).forEach { count ->
                                FilterChip(
                                    selected = maxTurns == count,
                                    onClick = { maxTurns = count },
                                    label = { Text("$count") }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Approval Gate antar giliran", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Switch(checked = approvalGate, onCheckedChange = { approvalGate = it })
                        }
                    }
                }

                item {
                    Text(
                        "Pilih Anggota sesuai urutan giliran (${orderedIds.size} dipilih):",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (accounts.isEmpty()) {
                    item {
                        Text(
                            "Belum ada akun. Tambah akun dulu di Dashboard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    items(accounts, key = { it.id }) { acc ->
                        val idx = orderedIds.indexOf(acc.id)
                        val selected = idx >= 0
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .clickable {
                                    if (selected) orderedIds.remove(acc.id) else orderedIds.add(acc.id)
                                }
                                .padding(vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = {
                                        if (selected) orderedIds.remove(acc.id) else orderedIds.add(acc.id)
                                    }
                                )
                                Text(acc.displayName, modifier = Modifier.weight(1f))
                                if (selected) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (selected) {
                                OutlinedTextField(
                                    value = roleByAccountId[acc.id] ?: "",
                                    onValueChange = { roleByAccountId[acc.id] = it },
                                    label = { Text("Peran ${acc.displayName} di grup (opsional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(start = 36.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val byId = accounts.associateBy { it.id }
                    val chosen = orderedIds.mapNotNull { id ->
                        byId[id]?.let { acc -> acc to roleByAccountId[id]?.trim()?.ifEmpty { null } }
                    }
                    onCreate(
                        name.trim().ifEmpty { "Grup Muse" },
                        mode,
                        chosen,
                        maxTurns,
                        approvalGate
                    )
                },
                enabled = orderedIds.isNotEmpty()
            ) { Text("Buat & Masuk") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

private fun formatRoomTime(ts: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))
