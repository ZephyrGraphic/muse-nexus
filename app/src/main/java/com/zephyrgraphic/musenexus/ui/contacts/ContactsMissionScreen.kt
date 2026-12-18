package com.zephyrgraphic.musenexus.ui.contacts

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.engine.AccountRuntimeState
import com.zephyrgraphic.musenexus.engine.RuntimeStatus
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.components.PulsingStatusDot
import com.zephyrgraphic.musenexus.ui.rooms.GroupRoomsViewModel
import com.zephyrgraphic.musenexus.ui.theme.StatusAmber
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusRose
import com.zephyrgraphic.musenexus.ui.theme.StatusSlate
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor
import kotlinx.coroutines.launch

/**
 * Tab 2 — Kontak & Mission-Control (QQ-style collapsible provider groups on Obsidian Dark, v3.0).
 * Houses:
 * - KPI + Warm RAM bar + Health Sweep + Smart Switch (jump to highest remaining quota account)
 * - Collapsible groups: Grup Saya, Muse · Meta, OpenAI API, Custom Sites
 * - Compact Quota Progress Bar + Reset Countdown + Lightweight Chat (⚡) + WebView + Cookie Import + 1-tap Ganti IP
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsMissionScreen(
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
    val runtimeMap by accountViewModel.runtimeStates.collectAsState()
    val warmIds by accountViewModel.warmAccountIds.collectAsState()
    val isSweeping by accountViewModel.isSweeping.collectAsState()
    val proxyPools by accountViewModel.proxyPools.collectAsState()

    val poolsById = remember(proxyPools) { proxyPools.associateBy { it.id } }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showPlusMenu by remember { mutableStateOf(false) }
    var showAddMuse by remember { mutableStateOf(false) }
    var showAddApi by remember { mutableStateOf(false) }
    var showAddSite by remember { mutableStateOf(false) }
    var cookieAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var configAccount by remember { mutableStateOf<AccountEntity?>(null) }

    // Collapsible QQ sections
    var expandGroups by remember { mutableStateOf(true) }
    var expandMuse by remember { mutableStateOf(true) }
    var expandApi by remember { mutableStateOf(true) }
    var expandSites by remember { mutableStateOf(true) }

    val museAccounts = remember(accountState.accounts) {
        accountState.accounts.filter { it.parsedProvider() == ProviderType.MUSE }
    }
    val apiAccounts = remember(accountState.accounts) {
        accountState.accounts.filter { it.parsedProvider() == ProviderType.OPENAI_API }
    }
    val siteAccounts = remember(accountState.accounts) {
        accountState.accounts.filter { it.parsedProvider() == ProviderType.CUSTOM_SITE }
    }

    val onlineCount = accountState.accounts.count { it.isLoggedIn }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Kontak & Armada", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        onClick = { accountViewModel.runHealthSweep() },
                        enabled = !isSweeping
                    ) {
                        if (isSweeping) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Cek kesehatan & kuota")
                        }
                    }
                    Box {
                        IconButton(onClick = { showPlusMenu = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah")
                        }
                        DropdownMenu(expanded = showPlusMenu, onDismissRequest = { showPlusMenu = false }) {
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
                                text = { Text("Buat Grup A2A / Commander") },
                                leadingIcon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                                onClick = { showPlusMenu = false; onCreateRoom() }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Mission-Control KPI & Smart Switch Card
            item(key = "kpi_header") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
                            KpiMini("Online", "$onlineCount/${accountState.accounts.size}", StatusEmerald)
                            KpiMini("Warm RAM", "${warmIds.size}/${accountViewModel.warmPool.maxSlots}", StatusAmber)
                            KpiMini("Grup", "${rooms.size}", MaterialTheme.colorScheme.primary)
                            KpiMini("Proxy Pool", "${proxyPools.size}", MaterialTheme.colorScheme.secondary)
                        }

                        accountState.lastSweepBanner?.let { banner ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = banner,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { accountViewModel.clearSweepBanner() }) {
                                        Text("OK", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    accountViewModel.findSmartSwitchTarget { target ->
                                        if (target != null) {
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    "Smart Switch -> ${target.displayName}" +
                                                        (target.quotaPercent?.let { " (Sisa $it%)" } ?: "")
                                                )
                                            }
                                            val openNative = target.parsedProvider() == ProviderType.OPENAI_API ||
                                                (target.parsedProvider() == ProviderType.MUSE && target.lightweightMode)
                                            if (openNative) onOpenDirectChat(target) else onOpenWebView(target)
                                        } else {
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar("Belum ada akun tersedia untuk Smart Switch")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusAmber)
                                Spacer(Modifier.width(4.dp))
                                Text("Smart Switch", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenProxyPools,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Filled.Router, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Proxy Pool", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 2. QQ Collapsible Section: Grup Saya
            item(key = "sec_groups") {
                CollapsibleSectionCard(
                    title = "Grup Saya",
                    count = rooms.size,
                    expanded = expandGroups,
                    onToggle = { expandGroups = !expandGroups },
                    actionLabel = "+ Grup",
                    onAction = onCreateRoom
                ) {
                    if (rooms.isEmpty()) {
                        Text(
                            "Belum ada ruang grup. Ketuk + Grup untuk membuat Roundtable atau Commander Dispatch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    } else {
                        rooms.forEach { room ->
                            GroupContactRow(room = room, onClick = { onOpenRoom(room.id) })
                        }
                    }
                }
            }

            // 3. QQ Collapsible Section: Muse · Meta
            item(key = "sec_muse") {
                CollapsibleSectionCard(
                    title = "Muse · Meta",
                    count = museAccounts.size,
                    expanded = expandMuse,
                    onToggle = { expandMuse = !expandMuse },
                    actionLabel = "+ Muse",
                    onAction = { showAddMuse = true }
                ) {
                    if (museAccounts.isEmpty()) {
                        Text(
                            "Belum ada akun Muse. Ketuk + Muse untuk menambahkan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    } else {
                        museAccounts.forEach { acc ->
                            AccountContactRow(
                                account = acc,
                                runtime = runtimeMap[acc.id],
                                isWarm = acc.id in warmIds,
                                poolsById = poolsById,
                                onDirectChat = { onOpenDirectChat(acc) },
                                onWebView = { onOpenWebView(acc) },
                                onCookie = { cookieAccount = acc },
                                onRotateIp = {
                                    accountViewModel.rotateAccountIp(acc) { msg ->
                                        coroutineScope.launch { snackbarHostState.showSnackbar("${acc.displayName}: $msg") }
                                    }
                                },
                                onConfig = { configAccount = acc }
                            )
                        }
                    }
                }
            }

            // 4. QQ Collapsible Section: OpenAI API
            item(key = "sec_api") {
                CollapsibleSectionCard(
                    title = "OpenAI-Compatible API",
                    count = apiAccounts.size,
                    expanded = expandApi,
                    onToggle = { expandApi = !expandApi },
                    actionLabel = "+ API",
                    onAction = { showAddApi = true }
                ) {
                    if (apiAccounts.isEmpty()) {
                        Text(
                            "Hubungkan Gemini, DeepSeek, OpenAI, OpenRouter, atau Ollama lokal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    } else {
                        apiAccounts.forEach { acc ->
                            AccountContactRow(
                                account = acc,
                                runtime = runtimeMap[acc.id],
                                isWarm = false,
                                poolsById = poolsById,
                                onDirectChat = { onOpenDirectChat(acc) },
                                onWebView = { onOpenDirectChat(acc) },
                                onCookie = null,
                                onRotateIp = {
                                    accountViewModel.rotateAccountIp(acc) { msg ->
                                        coroutineScope.launch { snackbarHostState.showSnackbar("${acc.displayName}: $msg") }
                                    }
                                },
                                onConfig = { configAccount = acc }
                            )
                        }
                    }
                }
            }

            // 5. QQ Collapsible Section: Custom Isolated Sites
            item(key = "sec_sites") {
                CollapsibleSectionCard(
                    title = "Situs Kustom Terisolasi",
                    count = siteAccounts.size,
                    expanded = expandSites,
                    onToggle = { expandSites = !expandSites },
                    actionLabel = "+ Situs",
                    onAction = { showAddSite = true }
                ) {
                    if (siteAccounts.isEmpty()) {
                        Text(
                            "Tambahkan ChatGPT, Claude, Gemini Web, Grok, atau situs AI lainnya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    } else {
                        siteAccounts.forEach { acc ->
                            AccountContactRow(
                                account = acc,
                                runtime = runtimeMap[acc.id],
                                isWarm = acc.id in warmIds,
                                poolsById = poolsById,
                                onDirectChat = { onOpenDirectChat(acc) },
                                onWebView = { onOpenWebView(acc) },
                                onCookie = { cookieAccount = acc },
                                onRotateIp = {
                                    accountViewModel.rotateAccountIp(acc) { msg ->
                                        coroutineScope.launch { snackbarHostState.showSnackbar("${acc.displayName}: $msg") }
                                    }
                                },
                                onConfig = { configAccount = acc }
                            )
                        }
                    }
                }
            }
        }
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
    cookieAccount?.let { acc ->
        CookieImportBottomSheet(
            account = acc,
            onExportCookies = { accountViewModel.exportAccountCookieHeader(acc) },
            onImportCookies = { raw, cb -> accountViewModel.importCookies(acc, raw, cb) },
            onDismiss = { cookieAccount = null }
        )
    }
    configAccount?.let { acc ->
        AccountConfigBottomSheet(
            account = acc,
            proxyPools = proxyPools,
            onDismiss = { configAccount = null },
            onRename = { accountViewModel.renameAccount(acc, it) },
            onUpdateRole = { accountViewModel.setDefaultRole(acc, it) },
            onToggleLightweight = { accountViewModel.toggleLightweightMode(acc, it) },
            onToggleNotify = { accountViewModel.setNotifyEnabled(acc, it) },
            onSaveAdvancedProxy = { poolId, override -> accountViewModel.setAdvancedProxy(acc, poolId, override) },
            onRotateIp = {
                accountViewModel.rotateAccountIp(acc) { msg ->
                    coroutineScope.launch { snackbarHostState.showSnackbar("${acc.displayName}: $msg") }
                }
            },
            onUpdateApi = { base, key, model -> accountViewModel.updateApiConfig(acc, base, key, model) },
            onUpdateSiteUrl = { url -> accountViewModel.updateSiteUrl(acc, url) },
            onLogout = { accountViewModel.logoutAccount(acc) },
            onDelete = { accountViewModel.deleteAccount(acc) }
        )
    }
}

@Composable
private fun KpiMini(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) { Text(actionLabel, style = MaterialTheme.typography.labelMedium) }
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun GroupContactRow(room: GroupRoomEntity, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(room.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = room.parsedMode().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AccountContactRow(
    account: AccountEntity,
    runtime: AccountRuntimeState?,
    isWarm: Boolean,
    poolsById: Map<String, ProxyPoolEntity>,
    onDirectChat: () -> Unit,
    onWebView: () -> Unit,
    onCookie: (() -> Unit)?,
    onRotateIp: () -> Unit,
    onConfig: () -> Unit
) {
    val provider = account.parsedProvider()
    val status = runtime?.status ?: if (account.isLoggedIn) RuntimeStatus.ONLINE_IDLE else RuntimeStatus.OFFLINE
    val dotColor = when (status) {
        RuntimeStatus.ONLINE_IDLE, RuntimeStatus.STREAMING, RuntimeStatus.IN_GROUP_TURN -> StatusEmerald
        RuntimeStatus.WARM_LOADING, RuntimeStatus.THINKING, RuntimeStatus.RATE_LIMITED -> StatusAmber
        RuntimeStatus.SESSION_EXPIRED, RuntimeStatus.ERROR -> StatusRose
        RuntimeStatus.OFFLINE -> StatusSlate
    }
    val resolvedProxy = remember(account, poolsById) { ProxyPoolResolver.resolveForAccount(account, poolsById) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(accountColorFor(account.displayName), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = account.displayName.trim().firstOrNull()?.uppercase() ?: "M",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    PulsingStatusDot(
                        color = dotColor,
                        isPulsing = status == RuntimeStatus.STREAMING || status == RuntimeStatus.THINKING,
                        size = 9.dp
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = account.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isWarm) {
                            Surface(shape = RoundedCornerShape(5.dp), color = StatusAmber.copy(alpha = 0.2f)) {
                                Text(
                                    "WARM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusAmber,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    val subtitle = buildString {
                        append(status.label)
                        account.email?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
                        if (provider == ProviderType.OPENAI_API) {
                            account.apiModel?.let { append(" • $it") }
                        } else if (provider == ProviderType.CUSTOM_SITE) {
                            account.siteUrl?.let { append(" • ${it.removePrefix("https://")}") }
                        }
                        resolvedProxy?.let { append(" • Proxy ${it.host}:${it.port}") }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onConfig, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Tune, contentDescription = "Konfigurasi", modifier = Modifier.size(18.dp))
                }
            }

            // Compact Quota Progress Bar + Reset Countdown (Muse & API)
            if (account.quotaPercent != null || !account.quotaInfo.isNullOrBlank()) {
                val pct = account.quotaPercent
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = account.quotaInfo ?: pct?.let { "Sisa $it%" }.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                pct == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                pct >= 40 -> StatusEmerald
                                pct >= 15 -> StatusAmber
                                else -> StatusRose
                            }
                        )
                        Text(
                            text = listOfNotNull(account.quotaResetText, account.extraQuotaInfo).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pct != null && provider == ProviderType.MUSE) {
                        LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            color = when {
                                pct >= 40 -> StatusEmerald
                                pct >= 15 -> StatusAmber
                                else -> StatusRose
                            },
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    }
                }
            }

            // Compact Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (provider == ProviderType.MUSE || provider == ProviderType.OPENAI_API) {
                    OutlinedButton(
                        onClick = onDirectChat,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(14.dp), tint = StatusAmber)
                        Spacer(Modifier.width(4.dp))
                        Text("Chat", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (provider != ProviderType.OPENAI_API) {
                    OutlinedButton(
                        onClick = onWebView,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("WebView", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (onCookie != null) {
                    IconButton(onClick = onCookie, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Cookie, contentDescription = "Import/Salin Cookie", modifier = Modifier.size(18.dp))
                    }
                }
                if (resolvedProxy != null || account.proxyPoolId != null) {
                    IconButton(onClick = onRotateIp, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Autorenew, contentDescription = "Ganti IP", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
