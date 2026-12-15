package com.zephyrgraphic.musenexus.ui.accounts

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
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.zephyrgraphic.musenexus.engine.RuntimeStatus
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
 * Live Command-Center Dashboard (v2.0):
 * Shows real-time runtime telemetry per account, Warm-Pool RAM utilization,
 * active group participation, 1-tap Health Sweep, and Wake/Hibernate controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: AccountViewModel,
    activeRoomCount: Int,
    onOpenAccount: (AccountEntity) -> Unit,
    onOpenGroupRooms: () -> Unit,
    onInspectAccount: (AccountEntity) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val runtimeStates by viewModel.runtimeStates.collectAsState()
    val warmIds by viewModel.warmAccountIds.collectAsState()
    val isSweeping by viewModel.isSweeping.collectAsState()
    val keepAliveRunning by viewModel.keepAliveRunning.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(DashboardFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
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
                        Text("Muse Nexus")
                        Text(
                            text = if (keepAliveRunning) "Keep-Alive 24/7 aktif" else "Standby",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (keepAliveRunning) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.runHealthSweep() },
                        enabled = !isSweeping && state.accounts.isNotEmpty()
                    ) {
                        if (isSweeping) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Cek semua akun")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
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
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    "Tambah minimal 2 akun Muse.ai untuk memantau status aktif dan menghubungkannya di ruang Group Chat A2A.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                )
                Button(onClick = { showAddDialog = true }) { Text("Tambah Akun Pertama") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "command_header") {
                    CommandSummaryHeader(
                        onlineCount = onlineCount,
                        totalCount = state.accounts.size,
                        generatingCount = generatingCount,
                        warmCount = warmIds.size,
                        maxWarmSlots = viewModel.warmPool.maxSlots,
                        activeRoomCount = activeRoomCount,
                        isSweeping = isSweeping,
                        onSweep = { viewModel.runHealthSweep() },
                        onOpenGroups = onOpenGroupRooms
                    )
                }

                state.lastSweepBanner?.let { banner ->
                    item(key = "sweep_banner") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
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
                                TextButton(onClick = { viewModel.clearSweepBanner() }) {
                                    Text("Tutup")
                                }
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

    if (showAddDialog) {
        AddAccountDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, role ->
                viewModel.addAccount(name, role)
                showAddDialog = false
            }
        )
    }

    accountToLogout?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToLogout = null },
            title = { Text("Logout dari akun ini?") },
            text = {
                Text(
                    "Sesi \"${account.displayName}\" dan WebView aktifnya akan dihentikan lalu dibersihkan. " +
                        "Akun tetap tersimpan di daftar."
                )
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

    accountToConfig?.let { account ->
        AccountSettingsDialog(
            account = account,
            onDismiss = { accountToConfig = null },
            onSaveProxy = { host, port -> viewModel.setProxy(account, host, port) },
            onClearProxy = { viewModel.setProxy(account, null, null) },
            onSaveRole = { role -> viewModel.setDefaultRole(account, role) },
            onNotifyChange = { enabled -> viewModel.setNotifyEnabled(account, enabled) }
        )
    }

    accountToRename?.let { account ->
        RenameAccountDialog(
            account = account,
            onDismiss = { accountToRename = null },
            onConfirm = { newName ->
                viewModel.renameAccount(account, newName)
                accountToRename = null
            }
        )
    }

    accountToDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToDelete = null },
            title = { Text("Hapus akun?") },
            text = { Text("\"${account.displayName}\" dan seluruh sesi profilnya akan dihapus permanen.") },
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
private fun CommandSummaryHeader(
    onlineCount: Int,
    totalCount: Int,
    generatingCount: Int,
    warmCount: Int,
    maxWarmSlots: Int,
    activeRoomCount: Int,
    isSweeping: Boolean,
    onSweep: () -> Unit,
    onOpenGroups: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricTile("Online", "$onlineCount/$totalCount", Modifier.weight(1f))
                MetricTile("Aktif", "$generatingCount", Modifier.weight(1f))
                MetricTile("Warm RAM", "$warmCount/$maxWarmSlots", Modifier.weight(1f))
                MetricTile("Grup", "$activeRoomCount", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSweep,
                    enabled = !isSweeping,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSweeping) "Mengecek…" else "Health Sweep", maxLines = 1)
                }
                Button(
                    onClick = onOpenGroups,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Grup A2A", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
    val statusColor = when (effectiveStatus) {
        RuntimeStatus.ONLINE_IDLE -> Color(0xFF2E7D32)
        RuntimeStatus.STREAMING, RuntimeStatus.THINKING, RuntimeStatus.IN_GROUP_TURN, RuntimeStatus.WARM_LOADING ->
            Color(0xFFEF6C00)
        RuntimeStatus.RATE_LIMITED, RuntimeStatus.SESSION_EXPIRED, RuntimeStatus.ERROR ->
            MaterialTheme.colorScheme.error
        RuntimeStatus.OFFLINE -> MaterialTheme.colorScheme.outline
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier.size(46.dp).background(
                            accountColorFor(account.displayName), CircleShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            account.displayName.trim().firstOrNull()?.uppercase() ?: "?",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Box(
                        modifier = Modifier.size(14.dp).background(statusColor, CircleShape)
                    )
                }

                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = account.displayName,
                            style = MaterialTheme.typography.titleMedium,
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
                                color = if (isWarm) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append("● ").append(effectiveStatus.label)
                            runtime?.activeRoomName?.let { append(" • ").append(it) }
                            runtime?.lastPingMs?.let { append(" • ").append(it).append("ms") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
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
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = runtime?.liveSnippet.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(8.dp)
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
                    text = "⚠ $err",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpen,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isWarm) "Buka Instan" else "Buka Chat")
                }
                OutlinedButton(
                    onClick = onToggleWarm,
                    modifier = Modifier.weight(1f)
                ) {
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

@Composable
fun AddAccountDialog(onDismiss: () -> Unit, onConfirm: (String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Akun Muse") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, role.ifBlank { null }) },
                enabled = name.isNotBlank()
            ) { Text("Tambah") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
fun RenameAccountDialog(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(account.displayName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ganti Nama Akun") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
fun AccountSettingsDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan — ${account.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notifikasi untuk akun ini", modifier = Modifier.weight(1f))
                    Switch(
                        checked = notify,
                        onCheckedChange = { notify = it; onNotifyChange(it) }
                    )
                }
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text("Peran default di grup (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Proxy (otomatis diserialisasi di grup jika antar akun berbeda proxy):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host proxy (opsional, mis. 103.152.1.20)") },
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
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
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
            }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                if (account.proxyHost != null) {
                    TextButton(onClick = { onClearProxy(); onDismiss() }) { Text("Hapus Proxy") }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}
