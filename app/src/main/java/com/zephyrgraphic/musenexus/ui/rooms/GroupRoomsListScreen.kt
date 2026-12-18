package com.zephyrgraphic.musenexus.ui.rooms

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.zephyrgraphic.musenexus.data.local.GroupRoomEntity
import com.zephyrgraphic.musenexus.ui.components.PulsingStatusDot
import com.zephyrgraphic.musenexus.ui.theme.StatusAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tab 2 — Persistent Multi-Account Group Chat Rooms list (v2.1 Obsidian).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupRoomsListScreen(
    viewModel: GroupRoomsViewModel,
    onCreateRoom: () -> Unit,
    onOpenRoom: (String) -> Unit
) {
    val rooms by viewModel.rooms.collectAsState()
    val runState by viewModel.orchestratorState.collectAsState()
    var roomToDelete by remember { mutableStateOf<GroupRoomEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Grup Chat A2A", fontWeight = FontWeight.Bold)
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
                onClick = onCreateRoom,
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
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    "Buat ruang grup agar akun-akun Muse.ai dapat saling berdiskusi, mereview, dan berbagi konteks otomatis di satu percakapan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
                )
                Button(onClick = onCreateRoom) {
                    Text("Buat Ruang Grup Pertama")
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
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isLive) StatusAmber else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenRoom(room.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                Box(
                                    modifier = Modifier.size(46.dp).background(
                                        if (isLive) StatusAmber else MaterialTheme.colorScheme.primaryContainer,
                                        CircleShape
                                    ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Forum,
                                        contentDescription = null,
                                        tint = if (isLive) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (isLive) {
                                    PulsingStatusDot(color = StatusAmber, isPulsing = true, size = 10.dp)
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f).padding(start = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                        runState.statusBanner ?: "Orkestrasi aktif…"
                                    } else {
                                        room.lastMessagePreview ?: "Belum ada percakapan — ketuk untuk mulai"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isLive) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant,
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

private fun formatRoomTime(ts: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))
