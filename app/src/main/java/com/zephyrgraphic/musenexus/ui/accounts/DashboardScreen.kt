package com.zephyrgraphic.musenexus.ui.accounts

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import com.zephyrgraphic.musenexus.data.webview.ProxyInput
import com.zephyrgraphic.musenexus.engine.AccountRuntimeState
import com.zephyrgraphic.musenexus.engine.OrchestratorRunState
import com.zephyrgraphic.musenexus.engine.RuntimeStatus
import com.zephyrgraphic.musenexus.ui.components.PulsingStatusDot
import com.zephyrgraphic.musenexus.ui.theme.StatusAmber
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusRose
import com.zephyrgraphic.musenexus.ui.theme.StatusSlate
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DashboardFilter(val label: String) {
    ALL("Semua"),
    ONLINE("Online"),
    ACTIVE_WARM("Warm / Aktif"),
    ISSUES("Bermasalah")
}

/**
 * Mission-Control Dashboard (v2.1 Obsidian Dark-First):
 * - Live Active Group Banner (monitor & control running A2A sessions from Dashboard).
 * - Elevated KPI telemetry card + visual Warm RAM bar + Wake Online / Sleep All batch actions.
 * - Animated pulsing status dots + keyboard-aware ModalBottomSheets for all forms.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: AccountViewModel,
    activeRoomCount: Int,
    onOpenAccount: (AccountEntity) -> Unit,
    onOpenGroupRooms: () -> Unit,
    onOpenActiveRoom: (String) -> Unit,
    onInspectAccount: (AccountEntity) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val runtimeStates by viewModel.runtimeStates.collectAsState()
    val warmIds by viewModel.warmAccountIds.collectAsState()
    val isSweeping by viewModel.isSweeping.collectAsState()
    val keepAliveRunning by viewModel.keepAliveRunning.collectAsState()
    val runState by viewModel.orchestratorState.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(DashboardFilter.ALL) }
    var showAddSheet by remember { mutableStateOf(false) }
    var accountToDelete by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToRename by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToLogout by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToConfig by remember { mutableStateOf<AccountEntity?>(null) }

    val onlineCount = state.accounts.count { acc ->
        val rt = runtimeStates[acc.id]
        acc.isLoggedIn && rt?.status != RuntimeStatus.SESSION_EXPIRED
    }
    val generatingCount = state.accounts.count { acc ->
        val st = runtimeStates[acc.id]?.status
        st == RuntimeStatus.STREAMING || st == RuntimeStatus.THINKING || st == RuntimeStatus.IN_GROUP_TURN
    }

    val filtered = remember(state.accounts, runtimeStates, warmIds, searchQuery, filter) {
        state.accounts.filter { account ->
            val rt = runtimeStates[account.id]
            val matchesSearch = searchQuery.isBlank() ||
                account.displayName.contains(searchQuery, ignoreCase = true) ||
                (account.email?.contains(searchQuery, ignoreCase = true) == true) ||
                (account.defaultRole?.contains(searchQuery, ignoreCase = true) == true)
            val matchesFilter = when (filter) {
                DashboardFilter.ALL -> true
                DashboardFilter.ONLINE -> account.isLoggedIn && rt?.status != RuntimeStatus.SESSION_EXPIRED
                DashboardFilter.ACTIVE_WARM -> account.id in warmIds ||
                    rt?.status == RuntimeStatus.STREAMING ||
                    rt?.status == RuntimeStatus.IN_GROUP_TURN
                DashboardFilter.ISSUES -> !account.isLoggedIn ||
                    rt?.status == RuntimeStatus.SESSION_EXPIRED ||
                    rt?.status == RuntimeStatus.RATE_LIMITED ||
                    rt?.status == RuntimeStatus.ERROR ||
                    !account.lastError.isNullOrBlank()
            }
            matchesSearch && matchesFilter
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Muse Nexus", fontWeight = FontWeight.Bold)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingStatusDot(
                                color = if (keepAliveRunning) StatusEmerald else StatusSlate,
                                isPulsing = keepAliveRunning && generatingCount > 0,
                                size = 7.dp
                            )
                            Text(
                                text = if (keepAliveRunning) "Keep-Alive 24/7 aktif" else "Standby",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (keepAliveRunning) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.runHealthSweep() },
                        enabled = !isSweeping && state.accounts.isNotEmpty()
                    ) {
                        if (isSweeping) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Health Sweep")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddSheet = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text("Tambah Akun") }
            )
        }
    ) { padding ->
        if (state.accounts.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier.size(88.dp).background(
                        MaterialTheme.colorScheme.primaryContainer, CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    "Belum ada akun Muse",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    "Tambahkan 2 atau lebih akun Muse.ai untuk memantau status aktif dan menghubungkannya di ruang Group Chat A2A.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
                )
                Button(onClick = { showAddSheet = true }) { Text("Tambah Akun Pertama") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (runState.isRunning && !runState.activeRoomId.isNullOrBlank()) {
                    item(key = "live_group_banner") {
                        LiveActiveGroupBanner(
                            runState = runState,
                            onEnterRoom = { onOpenActiveRoom(runState.activeRoomId!!) },
                            onPauseResume = {
                                if (runState.isPaused) viewModel.resumeActiveGroup()
                                else viewModel.pauseActiveGroup()
                            },
                            onStop = { viewModel.stopActiveGroup() }
                        )
                    }
                }

                item(key = "command_header") {
                    MissionControlHeader(
                        onlineCount = onlineCount,
                        totalCount = state.accounts.size,
                        generatingCount = generatingCount,
                        warmCount = warmIds.size,
                        maxWarmSlots = viewModel.warmPool.maxSlots,
                        activeRoomCount = activeRoomCount,
                        isSweeping = isSweeping,
                        onSweep = { viewModel.runHealthSweep() },
                        onWakeOnline = { viewModel.wakeOnlineAccounts() },
                        onSleepAll = { viewModel.hibernateAll() },
                        onOpenGroups = onOpenGroupRooms
                    )
                }

                state.lastSweepBanner?.let { banner ->
                    item(key = "sweep_banner") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.clearSweepBanner() }) { Text("Tutup") }
                            }
                        }
                    }
                }

                item(key = "filters_and_search") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DashboardFilter.entries) { option ->
                                FilterChip(
                                    selected = filter == option,
                                    onClick = { filter = option },
                                    label = { Text(option.label) }
                                )
                            }
                        }
                        if (state.accounts.size > 2) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Cari nama, email, atau peran") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "empty_filter") {
                        Text(
                            text = "Tidak ada akun yang cocok dengan filter saat ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                }

                items(filtered, key = { it.id }) { account ->
                    val rt = runtimeStates[account.id]
                    val isWarm = account.id in warmIds
                    LiveAccountCard(
                        account = account,
                        runtime = rt,
                        isWarm = isWarm,
                        onOpen = {
                            viewModel.switchAccount(account.id)
                            onOpenAccount(account)
                        },
                        onToggleWarm = {
                            if (isWarm) viewModel.hibernateAccount(account.id)
                            else viewModel.wakeAccount(account)
                        },
                        onInspect = { onInspectAccount(account) },
                        onConfig = { accountToConfig = account },
                        onRename = { accountToRename = account },
                        onLogout = { accountToLogout = account },
                        onDelete = { accountToDelete = account }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddAccountSheet(
            onDismiss = { showAddSheet = false },
            onConfirm = { name, role ->
                viewModel.addAccount(name, role)
                showAddSheet = false
            }
        )
    }

    accountToConfig?.let { account ->
        AccountSettingsSheet(
            account = account,
            onDismiss = { accountToConfig = null },
            onSaveProxy = { host, port -> viewModel.setProxy(account, host, port) },
            onClearProxy = { viewModel.setProxy(account, null, null) },
            onSaveRole = { role -> viewModel.setDefaultRole(account, role) },
            onNotifyChange = { enabled -> viewModel.setNotifyEnabled(account, enabled) }
        )
    }

    accountToRename?.let { account ->
        RenameAccountSheet(
            account = account,
            onDismiss = { accountToRename = null },
            onConfirm = { newName ->
                viewModel.renameAccount(account, newName)
                accountToRename = null
            }
        )
    }

    accountToLogout?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToLogout = null },
            title = { Text("Logout dari akun ini?") },
            text = {
                Text("Sesi \"${account.displayName}\" dan WebView aktifnya akan dibersihkan. Akun tetap tersimpan di daftar.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.logoutAccount(account)
                    accountToLogout = null
                }) { Text("Logout") }
            },
            dismissButton = {
                TextButton(onClick = { accountToLogout = null }) { Text("Batal") }
            }
        )
    }

    accountToDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToDelete = null },
            title = { Text("Hapus akun?") },
            text = { Text("\"${account.displayName}\" dan seluruh data sesi profilnya akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAccount(account)
                    accountToDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { accountToDelete = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun LiveActiveGroupBanner(
    runState: OrchestratorRunState,
    onEnterRoom: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, StatusAmber),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEnterRoom)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulsingStatusDot(color = StatusAmber, isPulsing = !runState.isPaused, size = 9.dp)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Grup Aktif: ${runState.activeRoomName ?: "Grup A2A"}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = runState.statusBanner ?: "Ronde ${runState.currentTurn}/${runState.maxTurns}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onPauseResume, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (runState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (runState.isPaused) "Lanjutkan" else "Jeda"
                    )
                }
                IconButton(onClick = onStop, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop")
                }
                TextButton(onClick = onEnterRoom) { Text("Masuk") }
            }
            if (runState.maxTurns > 0) {
                LinearProgressIndicator(
                    progress = { (runState.currentTurn.toFloat() / runState.maxTurns.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun MissionControlHeader(
    onlineCount: Int,
    totalCount: Int,
    generatingCount: Int,
    warmCount: Int,
    maxWarmSlots: Int,
    activeRoomCount: Int,
    isSweeping: Boolean,
    onSweep: () -> Unit,
    onWakeOnline: () -> Unit,
    onSleepAll: () -> Unit,
    onOpenGroups: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricTile("Online", "$onlineCount/$totalCount", StatusEmerald, Modifier.weight(1f))
                MetricTile("Aktif", "$generatingCount", if (generatingCount > 0) StatusAmber else StatusSlate, Modifier.weight(1f))
                MetricTile("Warm RAM", "$warmCount/$maxWarmSlots", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricTile("Grup", "$activeRoomCount", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Kapasitas Warm WebView Pool",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "$warmCount / $maxWarmSlots slot aktif",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LinearProgressIndicator(
                    progress = { (warmCount.toFloat() / maxWarmSlots.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSweep,
                    enabled = !isSweeping,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSweeping) "Cek…" else "Sweep", maxLines = 1)
                }
                OutlinedButton(
                    onClick = if (warmCount > 0) onSleepAll else onWakeOnline,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = if (warmCount > 0) Icons.Filled.PowerSettingsNew else Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (warmCount > 0) "Sleep All" else "Wake All", maxLines = 1)
                }
                Button(
                    onClick = onOpenGroups,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Grup", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tint)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LiveAccountCard(
    account: AccountEntity,
    runtime: AccountRuntimeState?,
    isWarm: Boolean,
    onOpen: () -> Unit,
    onToggleWarm: () -> Unit,
    onInspect: () -> Unit,
    onConfig: () -> Unit,
    onRename: () -> Unit,
    onLogout: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val effectiveStatus = when {
        runtime != null && runtime.status != RuntimeStatus.OFFLINE -> runtime.status
        account.isLoggedIn -> RuntimeStatus.ONLINE_IDLE
        else -> RuntimeStatus.OFFLINE
    }
    val isPulsing = effectiveStatus == RuntimeStatus.STREAMING ||
        effectiveStatus == RuntimeStatus.THINKING ||
        effectiveStatus == RuntimeStatus.IN_GROUP_TURN ||
        effectiveStatus == RuntimeStatus.WARM_LOADING
    val statusColor = when (effectiveStatus) {
        RuntimeStatus.ONLINE_IDLE -> StatusEmerald
        RuntimeStatus.STREAMING, RuntimeStatus.THINKING, RuntimeStatus.IN_GROUP_TURN, RuntimeStatus.WARM_LOADING -> StatusAmber
        RuntimeStatus.RATE_LIMITED, RuntimeStatus.SESSION_EXPIRED, RuntimeStatus.ERROR -> StatusRose
        RuntimeStatus.OFFLINE -> StatusSlate
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPulsing) StatusAmber.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier.size(48.dp).background(
                            accountColorFor(account.displayName), CircleShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            account.displayName.trim().firstOrNull()?.uppercase() ?: "?",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    PulsingStatusDot(color = statusColor, isPulsing = isPulsing, size = 11.dp)
                }

                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = account.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isWarm) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (isWarm) "WARM" else "COLD",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isWarm) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(effectiveStatus.label)
                            runtime?.activeRoomName?.let { append(" • ").append(it) }
                            runtime?.lastPingMs?.let { append(" • ").append(it).append("ms") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = account.email ?: if (account.isLoggedIn) "Sesi aktif" else "Belum login — ketuk untuk masuk",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Opsi akun")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Peran, Proxy & Notif") },
                            leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                            onClick = { menuExpanded = false; onConfig() }
                        )
                        DropdownMenuItem(
                            text = { Text("Kalibrasi / Live Inspector") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            onClick = { menuExpanded = false; onInspect() }
                        )
                        DropdownMenuItem(
                            text = { Text("Ganti Nama") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        if (account.isLoggedIn) {
                            DropdownMenuItem(
                                text = { Text("Logout Sesi") },
                                leadingIcon = { Icon(Icons.Filled.Logout, contentDescription = null) },
                                onClick = { menuExpanded = false; onLogout() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Hapus Akun") },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }

            if (!runtime?.liveSnippet.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = runtime?.liveSnippet.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            val metaParts = buildList {
                account.defaultRole?.takeIf { it.isNotBlank() }?.let { add("Peran: $it") }
                account.quotaInfo?.takeIf { it.isNotBlank() }?.let { add("Kuota: $it") }
                if (account.proxyHost != null && account.proxyPort != null) {
                    add("Proxy: ${account.proxyHost}:${account.proxyPort}")
                }
                if (account.lastHealthCheckAt > 0L) {
                    add("Cek: ${formatShortTime(account.lastHealthCheckAt)}")
                }
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val err = runtime?.errorNote ?: account.lastError
            if (!err.isNullOrBlank()) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusRose,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                    Text(if (isWarm) "Buka Instan" else "Buka Chat")
                }
                OutlinedButton(onClick = onToggleWarm, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (isWarm) Icons.Filled.PowerSettingsNew else Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isWarm) "Hibernate" else "Wake RAM")
                }
            }
        }
    }
}

private fun formatShortTime(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccountSheet(onDismiss: () -> Unit, onConfirm: (String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Tambah Akun Muse", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun, mis. Muse Utama") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Peran default opsional (mis. Reviewer / Coder)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(0.4f)) { Text("Batal") }
                Button(
                    onClick = { onConfirm(name, role.ifBlank { null }) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(0.6f)
                ) { Text("Tambah Akun") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RenameAccountSheet(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(account.displayName) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Ganti Nama Akun", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(0.4f)) { Text("Batal") }
                Button(
                    onClick = { onConfirm(name) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(0.6f)
                ) { Text("Simpan") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSettingsSheet(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onSaveProxy: (String, Int) -> Unit,
    onClearProxy: () -> Unit,
    onSaveRole: (String?) -> Unit,
    onNotifyChange: (Boolean) -> Unit
) {
    var role by remember(account.id) { mutableStateOf(account.defaultRole ?: "") }
    var host by remember(account.id) { mutableStateOf(account.proxyHost ?: "") }
    var port by remember(account.id) { mutableStateOf(account.proxyPort?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var notify by remember(account.id) { mutableStateOf(account.notifyEnabled) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Pengaturan — ${account.displayName}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notifikasi untuk akun ini", modifier = Modifier.weight(1f))
                Switch(checked = notify, onCheckedChange = { notify = it; onNotifyChange(it) })
            }
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Peran default di grup (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Proxy (otomatis diserialisasi di grup jika antar akun berbeda proxy):",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("Host proxy (mis. 103.152.1.20)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it },
                label = { Text("Port (mis. 8080)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { Text(it, color = StatusRose, style = MaterialTheme.typography.bodySmall) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (account.proxyHost != null) {
                    OutlinedButton(onClick = { onClearProxy(); onDismiss() }) { Text("Hapus Proxy") }
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(0.4f)) { Text("Batal") }
                Button(
                    onClick = {
                        onSaveRole(role.trim().ifEmpty { null })
                        if (host.isBlank() && port.isBlank()) {
                            if (account.proxyHost != null) onClearProxy()
                            onDismiss()
                        } else {
                            when (val r = ProxyInput.parse(host, port)) {
                                is ProxyInput.Result.Valid -> {
                                    onSaveProxy(r.host, r.port)
                                    onDismiss()
                                }
                                is ProxyInput.Result.Invalid -> error = r.reason
                            }
                        }
                    },
                    modifier = Modifier.weight(0.6f)
                ) { Text("Simpan") }
            }
        }
    }
}
