package com.zephyrgraphic.musenexus.ui.proxy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusRose

/**
 * Full-screen Router Proxy Pool & Dynamic IP Rotation Manager (v3.0).
 * Supports HTTP/HTTPS/SOCKS5, port range expansion (`:17891-17895`),
 * `{account}` / `{session}` / `{rand}` templates, and live latency + exit IP probing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyPoolScreen(
    viewModel: ProxyPoolViewModel,
    onBack: () -> Unit
) {
    val pools by viewModel.pools.collectAsState()
    val testingPoolId by viewModel.testingPoolId.collectAsState()
    val lastReport by viewModel.lastReport.collectAsState()
    val singleResult by viewModel.singleTestResult.collectAsState()
    val isTestingSingle by viewModel.isTestingSingle.collectAsState()

    var editingPool by remember { mutableStateOf<ProxyPoolEntity?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var quickTestUrl by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Router Proxy Pool", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateSheet = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Tambah Proxy Pool")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick Single Proxy Tester
            item(key = "quick_tester") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Tes Cepat Proxy & Cek Exit IP", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = quickTestUrl,
                            onValueChange = { quickTestUrl = it },
                            label = { Text("URL Proxy (http/https/socks5)") },
                            placeholder = { Text("socks5://user:pass@host:1080") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { viewModel.testSingleProxy(quickTestUrl) },
                            enabled = quickTestUrl.isNotBlank() && !isTestingSingle,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isTestingSingle) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Menguji Latensi & IP...")
                            } else {
                                Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tes Latensi & Exit IP")
                            }
                        }
                        singleResult?.let { res ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (res.success) {
                                        "OK (${res.proxyLabel}) • ${res.latencyMs}ms • Exit IP: ${res.exitIp ?: "-"}"
                                    } else {
                                        "Gagal (${res.proxyLabel}): ${res.error}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (res.success) StatusEmerald else StatusRose,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Latest Pool Test Report Details
            lastReport?.let { rep ->
                item(key = "last_report") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Hasil Tes Pool: ${rep.summary}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            rep.details.forEach { d ->
                                Text(
                                    text = if (d.success) {
                                        "• [OK] ${d.proxyLabel} -> ${d.latencyMs}ms (IP ${d.exitIp ?: "-"})"
                                    } else {
                                        "• [ERR] ${d.proxyLabel} -> ${d.error}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (d.success) StatusEmerald else StatusRose
                                )
                            }
                        }
                    }
                }
            }

            if (pools.isEmpty()) {
                item(key = "empty_pools") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Belum ada Router Proxy Pool", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "Tambahkan pool node HTTP/HTTPS/SOCKS5, rentang port seperti http://127.0.0.1:17891-17895, atau template sticky/dinamis seperti socks5://user-{session}:pass@host:1080.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(pools, key = { it.id }) { pool ->
                    val expandedCount = remember(pool.nodesText) {
                        ProxyPoolResolver.expandNodeTemplates(pool.nodesText).size
                    }
                    val isTesting = testingPoolId == pool.id
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pool.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "$expandedCount node terdeteksi • " +
                                            if (pool.dynamicRotation) "Rotasi Dinamis Aktif" else "Sticky per Akun",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editingPool = pool }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit pool")
                                }
                                IconButton(onClick = { viewModel.deletePool(pool.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Hapus pool", tint = StatusRose)
                                }
                            }
                            pool.lastTestSummary?.let { summary ->
                                Text(
                                    text = "Tes terakhir: $summary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusEmerald
                                )
                            }
                            HorizontalDivider()
                            OutlinedButton(
                                onClick = { viewModel.testPool(pool) },
                                enabled = testingPoolId == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isTesting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Menguji node pool...")
                                } else {
                                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tes Pool & Cek Exit IP")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet || editingPool != null) {
        val current = editingPool
        var name by remember(current?.id) { mutableStateOf(current?.name.orEmpty()) }
        var nodesText by remember(current?.id) { mutableStateOf(current?.nodesText.orEmpty()) }
        var dynamicRot by remember(current?.id) { mutableStateOf(current?.dynamicRotation ?: false) }

        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false; editingPool = null },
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
                    if (current == null) "Tambah Router Proxy Pool" else "Edit Proxy Pool",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Pool (mis. Clash Lokal / Residential SG)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nodesText,
                    onValueChange = { nodesText = it },
                    label = { Text("Daftar Node (1 per baris, dukung rentang port & template)") },
                    placeholder = { Text("http://127.0.0.1:17891-17895\nsocks5://user-{session}:pass@host:1080") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Placeholder didukung: {account}, {session} (untuk 1-tap Ganti IP), {rand}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Rotasi Node Dinamis saat Ganti IP")
                        Text(
                            "Pindah node otomatis ketika tombol Ganti IP ditekan pada akun.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = dynamicRot, onCheckedChange = { dynamicRot = it })
                }
                Button(
                    onClick = {
                        viewModel.savePool(current?.id, name, nodesText, dynamicRot)
                        showCreateSheet = false
                        editingPool = null
                    },
                    enabled = name.isNotBlank() && nodesText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Simpan Proxy Pool") }
            }
        }
    }
}
