package com.zephyrgraphic.musenexus.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import com.zephyrgraphic.musenexus.ui.accounts.AccountViewModel
import com.zephyrgraphic.musenexus.ui.lock.SettingsViewModel

/**
 * Tab 4 — Settings, Keep-Alive 24/7 Controls, Backup/Restore, and Built-in
 * Live Calibration Inspector (v2.0).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsAndInspectorScreen(
    settingsViewModel: SettingsViewModel,
    accountViewModel: AccountViewModel,
    preselectedInspectAccountId: String? = null,
    onOpenProxyPools: () -> Unit = {}
) {
    val context = LocalContext.current
    val accountState by accountViewModel.uiState.collectAsState()
    val biometricEnabled by settingsViewModel.biometricLockEnabled.collectAsState()
    val themeMode by settingsViewModel.themeMode.collectAsState()
    val dynamicColor by settingsViewModel.dynamicColor.collectAsState()
    val bgCheckEnabled by settingsViewModel.bgCheckEnabled.collectAsState()
    val keepAliveEnabled by settingsViewModel.keepAliveEnabled.collectAsState()
    val keepAliveRunning by settingsViewModel.keepAliveRunning.collectAsState()
    val warmPoolMaxSize by settingsViewModel.warmPoolMaxSize.collectAsState()
    val warmIds by settingsViewModel.warmAccountIds.collectAsState()
    val protocolAccelEnabled by settingsViewModel.protocolAccelEnabled.collectAsState()
    val autoApproveSafeEnabled by settingsViewModel.autoApproveSafeEnabled.collectAsState()
    val calibration by settingsViewModel.calibrationConfig.collectAsState()
    val snapshot by settingsViewModel.inspectorSnapshot.collectAsState()
    val isCapturing by settingsViewModel.isCapturing.collectAsState()

    var selectedInspectId by remember(preselectedInspectAccountId, accountState.accounts) {
        mutableStateOf(
            preselectedInspectAccountId
                ?: accountState.accounts.firstOrNull { it.isLoggedIn }?.id
                ?: accountState.accounts.firstOrNull()?.id
        )
    }

    // Editable calibration form synced with CalibrationStore
    var baseUrl by remember(calibration) { mutableStateOf(calibration.baseUrl) }
    var cookieMarkers by remember(calibration) { mutableStateOf(calibration.sessionCookieMarkers.joinToString(", ")) }
    var inputSel by remember(calibration) { mutableStateOf(calibration.inputSelector) }
    var sendSel by remember(calibration) { mutableStateOf(calibration.sendButtonSelector) }
    var stopSel by remember(calibration) { mutableStateOf(calibration.stopButtonSelector) }
    var msgSel by remember(calibration) { mutableStateOf(calibration.messageSelector) }
    var streamPat by remember(calibration) { mutableStateOf(calibration.streamUrlPattern) }
    var rateWords by remember(calibration) { mutableStateOf(calibration.rateLimitKeywords.joinToString(", ")) }
    var statusDialogMessage by remember { mutableStateOf<String?>(null) }

    var showExportPassDialog by remember { mutableStateOf(false) }
    var showImportPassDialog by remember { mutableStateOf(false) }
    var pendingExportPass by remember { mutableStateOf("") }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(preselectedInspectAccountId) {
        if (!preselectedInspectAccountId.isNullOrBlank()) {
            selectedInspectId = preselectedInspectAccountId
            val target = accountState.accounts.firstOrNull { it.id == preselectedInspectAccountId }
            if (target != null) settingsViewModel.captureInspector(target)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: error("Tidak bisa membuka file tujuan")
                out.use { it.write(accountViewModel.exportJson().toByteArray(Charsets.UTF_8)) }
                statusDialogMessage = "Ekspor JSON selesai."
            }.onFailure { statusDialogMessage = "Ekspor gagal: ${it.message}" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                accountViewModel.importAccounts(text) { added ->
                    statusDialogMessage = "Impor selesai: $added akun ditambahkan."
                }
            }.onFailure { statusDialogMessage = "Impor gagal: file tidak bisa dibaca." }
        }
    }
    val exportMuseLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingExportPass.isNotEmpty()) {
            runCatching {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: error("Tidak bisa membuka file tujuan")
                out.use { it.write(accountViewModel.exportEncrypted(pendingExportPass)) }
                statusDialogMessage = "Ekspor terenkripsi (.muse) selesai."
            }.onFailure { statusDialogMessage = "Ekspor terenkripsi gagal: ${it.message}" }
        }
        // Passphrase tidak boleh tertinggal di state, termasuk saat batal.
        pendingExportPass = ""
    }
    val importMuseLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                when {
                    bytes == null -> statusDialogMessage = "Impor gagal: file tidak bisa dibaca."
                    bytes.size > 5 * 1024 * 1024 ->
                        statusDialogMessage = "Impor gagal: file terlalu besar (maks 5 MB)."
                    else -> {
                        pendingImportBytes = bytes
                        showImportPassDialog = true
                    }
                }
            }.onFailure { statusDialogMessage = "Impor gagal: file tidak bisa dibaca." }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Saya — Engine & Setelan", fontWeight = FontWeight.Bold) }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. Native Protocol Acceleration & Proxy Pool (v3.0)
            item(key = "v3_protocol_proxy") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Protokol Native Muse & Proxy (v3.0)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Akselerasi Protokol Native Muse (Noise_XX)")
                                Text(
                                    "Kirim chat & sinkron kuota langsung via HTTPS/Noise WebSocket. Fallback otomatis ke Warm WebView jika CVM butuh attestasi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = protocolAccelEnabled,
                                onCheckedChange = { settingsViewModel.setProtocolAccelEnabled(it) }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Approve Izin Alat Aman")
                                Text(
                                    "Menyetujui otomatis izin baca/pencarian aman; tetap memblokir hapus file, logout, pembayaran, dan password.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = autoApproveSafeEnabled,
                                onCheckedChange = { settingsViewModel.setAutoApproveSafeEnabled(it) }
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenProxyPools,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Router, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Kelola Router Proxy Pool & Tes Exit IP")
                        }
                    }
                }
            }

            // 1. Keep-Alive & Warm Pool
            item(key = "engine_controls") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Engine 24/7 & Warm Pool", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Keep-Alive Foreground Service 24/7")
                                Text(
                                    text = if (keepAliveRunning) "Status: Berjalan di background" else "Status: Berhenti",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = keepAliveEnabled,
                                onCheckedChange = { settingsViewModel.setKeepAliveEnabled(it) }
                            )
                        }

                        Text("Kapasitas Warm WebView Pool (${warmIds.size}/$warmPoolMaxSize aktif)", style = MaterialTheme.typography.bodyMedium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val options = listOf(2, 3, 4)
                            options.forEachIndexed { idx, count ->
                                SegmentedButton(
                                    selected = warmPoolMaxSize == count,
                                    onClick = { settingsViewModel.setWarmPoolMaxSize(count) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                                    label = { Text("$count Slot") }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { settingsViewModel.hibernateAllWarm() },
                                enabled = warmIds.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Hibernate Semua")
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        Intent(
                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    } else {
                                        Intent(Settings.ACTION_SETTINGS)
                                    }
                                    runCatching { context.startActivity(intent) }.onFailure {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Baterai")
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Cek sesi cadangan WorkManager (6 jam)", modifier = Modifier.weight(1f))
                            Switch(checked = bgCheckEnabled, onCheckedChange = { settingsViewModel.setBgCheckEnabled(it) })
                        }
                    }
                }
            }

            // 2. Built-in Live Calibration Inspector
            item(key = "live_inspector") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Live Calibration Inspector", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Inspeksi halaman Muse.ai langsung dari akun aktif di HP untuk mengunci nama cookie, selector input/kirim/pesan, dan endpoint SSE tanpa rebuild APK.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (accountState.accounts.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                accountState.accounts.forEach { acc ->
                                    FilterChip(
                                        selected = selectedInspectId == acc.id,
                                        onClick = { selectedInspectId = acc.id },
                                        label = { Text(acc.displayName) }
                                    )
                                }
                            }
                            val targetAcc: AccountEntity? = accountState.accounts.firstOrNull { it.id == selectedInspectId }
                            Button(
                                onClick = { if (targetAcc != null) settingsViewModel.captureInspector(targetAcc) },
                                enabled = targetAcc != null && !isCapturing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isCapturing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Memindai DOM & Cookie…")
                                } else {
                                    Text("Probe Halaman Akun Terpilih")
                                }
                            }
                        } else {
                            Text(
                                "Tambahkan & login minimal 1 akun dulu untuk memindai halaman live.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        snapshot?.let { snap ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Hasil Probe: ${snap.accountName}", style = MaterialTheme.typography.labelLarge)
                                    Text("URL: ${snap.pageUrl}", style = MaterialTheme.typography.bodySmall)

                                    if (snap.cookieNames.isNotEmpty()) {
                                        Text("Nama Cookie Terdeteksi (ketuk untuk tambah ke marker sesi):", style = MaterialTheme.typography.labelSmall)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            snap.cookieNames.forEach { cName ->
                                                AssistChip(
                                                    onClick = {
                                                        val cur = CalibrationConfig.parseCsv(cookieMarkers)
                                                        if (cName !in cur) {
                                                            cookieMarkers = (cur + cName).joinToString(", ")
                                                        }
                                                    },
                                                    label = { Text(cName) }
                                                )
                                            }
                                        }
                                    }

                                    if (snap.detectedInputs.isNotEmpty()) {
                                        Text("Kandidat Input (ketuk untuk pakai):", style = MaterialTheme.typography.labelSmall)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            snap.detectedInputs.forEach { sel ->
                                                AssistChip(onClick = { inputSel = sel }, label = { Text(sel) })
                                            }
                                        }
                                    }

                                    if (snap.detectedButtons.isNotEmpty()) {
                                        Text("Kandidat Tombol (ketuk untuk pakai sebagai Send):", style = MaterialTheme.typography.labelSmall)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            snap.detectedButtons.take(8).forEach { sel ->
                                                AssistChip(onClick = { sendSel = sel }, label = { Text(sel) })
                                            }
                                        }
                                    }

                                    if (snap.detectedMessages.isNotEmpty()) {
                                        Text("Kandidat Kontainer Pesan (ketuk untuk pakai):", style = MaterialTheme.typography.labelSmall)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            snap.detectedMessages.forEach { sel ->
                                                AssistChip(onClick = { msgSel = sel }, label = { Text(sel) })
                                            }
                                        }
                                    }

                                    if (snap.recentNetworkUrls.isNotEmpty()) {
                                        Text("Log Network / SSE Terakhir:", style = MaterialTheme.typography.labelSmall)
                                        snap.recentNetworkUrls.takeLast(6).forEach { u ->
                                            Text("• $u", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL Muse") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = cookieMarkers,
                            onValueChange = { cookieMarkers = it },
                            label = { Text("Marker Cookie Sesi (pisah koma)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = inputSel,
                            onValueChange = { inputSel = it },
                            label = { Text("CSS Selector Input Chat") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sendSel,
                            onValueChange = { sendSel = it },
                            label = { Text("CSS Selector Tombol Kirim") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = stopSel,
                            onValueChange = { stopSel = it },
                            label = { Text("CSS Selector Tombol Stop Generating") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = msgSel,
                            onValueChange = { msgSel = it },
                            label = { Text("CSS Selector Pesan Asisten") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = streamPat,
                            onValueChange = { streamPat = it },
                            label = { Text("Regex URL Stream / SSE") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = rateWords,
                            onValueChange = { rateWords = it },
                            label = { Text("Kata Kunci Deteksi Rate-Limit (pisah koma)") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    settingsViewModel.resetCalibration()
                                    statusDialogMessage = "Kalibrasi dikembalikan ke default dan langsung diterapkan."
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Reset Default") }
                            Button(
                                onClick = {
                                    settingsViewModel.saveCalibration(
                                        CalibrationConfig(
                                            baseUrl = baseUrl,
                                            sessionCookieMarkers = CalibrationConfig.parseCsv(cookieMarkers),
                                            inputSelector = inputSel,
                                            sendButtonSelector = sendSel,
                                            stopButtonSelector = stopSel,
                                            messageSelector = msgSel,
                                            streamUrlPattern = streamPat,
                                            rateLimitKeywords = CalibrationConfig.parseCsv(rateWords)
                                        )
                                    )
                                    statusDialogMessage = "Kalibrasi tersimpan dan langsung diterapkan ke semua Warm WebView."
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Simpan Live") }
                        }
                    }
                }
            }

            // 3. Security & Theme
            item(key = "security_theme") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Keamanan & Tampilan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Kunci biometrik / PIN perangkat", modifier = Modifier.weight(1f))
                            Switch(checked = biometricEnabled, onCheckedChange = { settingsViewModel.setBiometricLockEnabled(it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Warna dinamis (Material You)", modifier = Modifier.weight(1f))
                            Switch(checked = dynamicColor, onCheckedChange = { settingsViewModel.setDynamicColor(it) })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf(0 to "Sistem", 1 to "Terang", 2 to "Gelap").forEach { (mode, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = themeMode == mode,
                                        onClick = { settingsViewModel.setThemeMode(mode) }
                                    )
                                    Text(label)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Backup & Restore
            item(key = "backup_restore") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Backup & Restore Metadata Akun", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Hanya mengekspor metadata akun (nama + email); cookie sesi tetap terisolasi di perangkat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("muse-nexus-accounts.json") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Ekspor JSON") }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Impor JSON") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showExportPassDialog = true },
                                modifier = Modifier.weight(1f)
                            ) { Text("Ekspor .muse") }
                            OutlinedButton(
                                onClick = { importMuseLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Impor .muse") }
                        }
                    }
                }
            }
        }
    }

    statusDialogMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { statusDialogMessage = null },
            title = { Text("Muse Nexus") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { statusDialogMessage = null }) { Text("OK") } }
        )
    }

    if (showExportPassDialog) {
        EncryptedPassphraseDialog(
            title = "Ekspor Terenkripsi (.muse)",
            confirmLabel = "Lanjut Ekspor",
            requireConfirm = true,
            onDismiss = { showExportPassDialog = false },
            onConfirm = { pass ->
                pendingExportPass = pass
                showExportPassDialog = false
                exportMuseLauncher.launch("muse-nexus-backup.muse")
            }
        )
    }

    if (showImportPassDialog) {
        EncryptedPassphraseDialog(
            title = "Impor Terenkripsi (.muse)",
            confirmLabel = "Buka & Impor",
            requireConfirm = false,
            onDismiss = { showImportPassDialog = false; pendingImportBytes = null },
            onConfirm = { pass ->
                val bytes = pendingImportBytes
                showImportPassDialog = false
                pendingImportBytes = null
                if (bytes != null) {
                    accountViewModel.importEncrypted(
                        fileBytes = bytes,
                        passphrase = pass,
                        onDone = { added -> statusDialogMessage = "Impor terenkripsi selesai: $added akun ditambahkan." },
                        onError = { err -> statusDialogMessage = "Impor terenkripsi gagal: $err" }
                    )
                }
            }
        )
    }
}

@Composable
private fun EncryptedPassphraseDialog(
    title: String,
    confirmLabel: String,
    requireConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Kata sandi (min. 6 karakter)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (requireConfirm) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it },
                        label = { Text("Ulangi kata sandi") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    passphrase.length < 6 -> error = "Kata sandi minimal 6 karakter"
                    requireConfirm && confirmation != passphrase -> error = "Pengulangan kata sandi tidak sama"
                    else -> onConfirm(passphrase)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
