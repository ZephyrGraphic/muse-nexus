package com.zephyrgraphic.musenexus.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: AccountViewModel,
    onOpenAccount: (AccountEntity) -> Unit,
    onOpenGroupChat: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var accountToDelete by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToRename by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToLogout by remember { mutableStateOf<AccountEntity?>(null) }
    var accountToProxy by remember { mutableStateOf<AccountEntity?>(null) }
    var showLockSettings by remember { mutableStateOf(false) }
    var showThemeSettings by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    val settingsViewModel: com.zephyrgraphic.musenexus.ui.lock.SettingsViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()
    val biometricEnabled by settingsViewModel.biometricLockEnabled.collectAsState()
    val themeMode by settingsViewModel.themeMode.collectAsState()
    val dynamicColor by settingsViewModel.dynamicColor.collectAsState()
    val bgCheckEnabled by settingsViewModel.bgCheckEnabled.collectAsState()
    var showExportPassDialog by remember { mutableStateOf(false) }
    var showImportPassDialog by remember { mutableStateOf(false) }
    var pendingExportPass by remember { mutableStateOf("") }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportJson().toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                viewModel.importAccounts(text) { added ->
                    importMessage = "Impor selesai: $added akun ditambahkan."
                }
            }.onFailure { importMessage = "Impor gagal: file tidak bisa dibaca." }
        }
    }
    // AF-06 encrypted .muse export/import launchers.
    val exportMuseLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingExportPass.isNotEmpty()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportEncrypted(pendingExportPass))
                }
                importMessage = "Ekspor terenkripsi (.muse) selesai."
            }.onFailure { importMessage = "Ekspor terenkripsi gagal: ${it.message}" }
            pendingExportPass = ""
        }
    }
    val importMuseLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                pendingImportBytes = context.contentResolver.openInputStream(uri)?.readBytes()
                if (pendingImportBytes != null) showImportPassDialog = true
                else importMessage = "Impor gagal: file tidak bisa dibaca."
            }.onFailure { importMessage = "Impor gagal: file tidak bisa dibaca." }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Muse Nexus") },
                actions = {
                    IconButton(onClick = { showLockSettings = true }) {
                        Icon(Icons.Filled.Lock, contentDescription = "Pengaturan kunci aplikasi")
                    }
                    IconButton(onClick = onOpenGroupChat) {
                        Icon(Icons.Filled.Groups, contentDescription = "Group Chat")
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Menu lainnya")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tema & Tampilan") },
                                onClick = { showOverflowMenu = false; showThemeSettings = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Ekspor Konfigurasi (JSON)") },
                                onClick = {
                                    showOverflowMenu = false
                                    exportLauncher.launch("muse-nexus-accounts.json")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Impor Konfigurasi") },
                                onClick = {
                                    showOverflowMenu = false
                                    importLauncher.launch(arrayOf("application/json", "text/plain"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ekspor Terenkripsi (.muse)") },
                                onClick = {
                                    showOverflowMenu = false
                                    showExportPassDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Impor Terenkripsi (.muse)") },
                                onClick = {
                                    showOverflowMenu = false
                                    importMuseLauncher.launch(arrayOf("*/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text("Cek Sesi Berkala (6 jam): ${if (bgCheckEnabled) "Aktif" else "Nonaktif"}")
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    settingsViewModel.setBgCheckEnabled(!bgCheckEnabled)
                                }
                            )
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
                    "Belum ada akun",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    "Tambah akun Muse.ai pertamamu — setiap akun punya sesi yang terisolasi penuh.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                )
                Button(onClick = { showAddDialog = true }) { Text("Tambah Akun") }
            }
        } else {
            var searchQuery by remember { mutableStateOf("") }
            val filtered = state.accounts.filter { account ->
                searchQuery.isBlank() ||
                    account.displayName.contains(searchQuery, ignoreCase = true) ||
                    (account.email?.contains(searchQuery, ignoreCase = true) == true)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${state.accounts.size} akun • ${state.accounts.count { it.isLoggedIn }} online",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Cari akun") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    item { Text("Tidak ada akun yang cocok dengan \"$searchQuery\".") }
                }
                items(filtered, key = { it.id }) { account ->
                    AccountCard(
                        account = account,
                        onClick = {
                            viewModel.switchAccount(account.id)
                            onOpenAccount(account)
                        },
                        onDelete = { accountToDelete = account },
                        onRename = { accountToRename = account },
                        onLogout = { accountToLogout = account },
                        onProxy = { accountToProxy = account }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddAccountDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name ->
                viewModel.addAccount(name)
                showAddDialog = false
            }
        )
    }

    if (showLockSettings) {
        AlertDialog(
            onDismissRequest = { showLockSettings = false },
            title = { Text("Kunci Aplikasi") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kunci biometrik / PIN perangkat", modifier = Modifier.weight(1f))
                    Switch(
                        checked = biometricEnabled,
                        onCheckedChange = { settingsViewModel.setBiometricLockEnabled(it) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLockSettings = false }) { Text("Tutup") }
            }
        )
    }

    if (showThemeSettings) {
        AlertDialog(
            onDismissRequest = { showThemeSettings = false },
            title = { Text("Tema & Tampilan") },
            text = {
                Column {
                    listOf(0 to "Ikuti sistem", 1 to "Terang", 2 to "Gelap").forEach { (mode, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = themeMode == mode,
                                onClick = { settingsViewModel.setThemeMode(mode) }
                            )
                            Text(label)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Warna dinamis (Material You)", modifier = Modifier.weight(1f))
                        Switch(
                            checked = dynamicColor,
                            onCheckedChange = { settingsViewModel.setDynamicColor(it) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeSettings = false }) { Text("Tutup") }
            }
        )
    }

    importMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { importMessage = null },
            title = { Text("Impor Konfigurasi") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { importMessage = null }) { Text("OK") }
            }
        )
    }

    if (showExportPassDialog) {
        PassphraseDialog(
            title = "Ekspor Terenkripsi (.muse)",
            confirmLabel = "Lanjut Ekspor",
            requireConfirm = true,
            onDismiss = { showExportPassDialog = false },
            onConfirm = { passphrase ->
                pendingExportPass = passphrase
                showExportPassDialog = false
                exportMuseLauncher.launch("muse-nexus-backup.muse")
            }
        )
    }

    if (showImportPassDialog) {
        PassphraseDialog(
            title = "Impor Terenkripsi (.muse)",
            confirmLabel = "Buka & Impor",
            requireConfirm = false,
            onDismiss = { showImportPassDialog = false; pendingImportBytes = null },
            onConfirm = { passphrase ->
                val bytes = pendingImportBytes
                showImportPassDialog = false
                pendingImportBytes = null
                if (bytes != null) {
                    viewModel.importEncrypted(
                        bytes, passphrase,
                        onDone = { added ->
                            importMessage = "Impor terenkripsi selesai: $added akun ditambahkan."
                        },
                        onError = { error ->
                            importMessage = "Impor terenkripsi gagal: $error"
                        }
                    )
                }
            }
        )
    }

    accountToLogout?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToLogout = null },
            title = { Text("Logout dari akun ini?") },
            text = {
                Text(
                    "Sesi \"${account.displayName}\" akan dihapus dari perangkat " +
                        "(cookie & penyimpanan profil dibersihkan). Akunnya tetap ada; " +
                        "kamu perlu login lagi saat membukanya."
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

    accountToProxy?.let { account ->
        ProxyDialog(
            account = account,
            onDismiss = { accountToProxy = null },
            onSave = { host, port ->
                viewModel.setProxy(account, host, port)
                accountToProxy = null
            },
            onClear = {
                viewModel.setProxy(account, null, null)
                accountToProxy = null
            },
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
            text = { Text("\"${account.displayName}\" dan data sesi profilnya akan dihapus.") },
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
private fun AccountCard(
    account: AccountEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onLogout: () -> Unit,
    onProxy: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    modifier = Modifier.size(48.dp).background(
                        com.zephyrgraphic.musenexus.ui.theme.accountColorFor(account.displayName),
                        CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        account.displayName.trim().firstOrNull()?.uppercase() ?: "?",
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                Box(
                    modifier = Modifier.size(14.dp).background(
                        if (account.isLoggedIn) androidx.compose.ui.graphics.Color(0xFF2E7D32)
                        else MaterialTheme.colorScheme.outline,
                        CircleShape
                    )
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(account.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = account.email ?: if (account.isLoggedIn) "Logged in" else "Belum login",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = if (account.isLoggedIn) "● Online" else "○ Offline",
                    style = MaterialTheme.typography.bodySmall
                )
                account.quotaInfo?.let { quota ->
                    Text(
                        text = "Kuota: $quota",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (account.proxyHost != null && account.proxyPort != null) {
                    Text(
                        text = "Proxy: ${account.proxyHost}:${account.proxyPort}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            TextButton(onClick = onClick) { Text("Switch") }
            if (account.isLoggedIn) {
                IconButton(onClick = onLogout) {
                    Icon(Icons.Filled.Logout, contentDescription = "Logout akun")
                }
            }
            IconButton(onClick = onProxy) {
                Icon(Icons.Filled.VpnKey, contentDescription = "Atur proxy akun")
            }
            IconButton(onClick = onRename) {
                Icon(Icons.Filled.Edit, contentDescription = "Ganti nama akun")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Hapus akun")
            }
        }
    }
}

@Composable
fun AddAccountDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Akun") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun, mis. Akun Utama") },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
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
                singleLine = true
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
fun ProxyDialog(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
    onClear: () -> Unit,
    onNotifyChange: (Boolean) -> Unit
) {
    var host by remember(account.id) { mutableStateOf(account.proxyHost ?: "") }
    var port by remember(account.id) { mutableStateOf(account.proxyPort?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var notify by remember(account.id) { mutableStateOf(account.notifyEnabled) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Akun — ${account.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notifikasi untuk agen ini", modifier = Modifier.weight(1f))
                    Switch(
                        checked = notify,
                        onCheckedChange = { notify = it; onNotifyChange(it) }
                    )
                }
                Text(
                    "Proxy diterapkan saat akun ini dibuka (ProxyController Android " +
                        "bersifat global per aplikasi, jadi proxy akun yang sedang aktif yang berlaku)."
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host (mis. 103.152.1.20)") },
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
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (val r = com.zephyrgraphic.musenexus.data.webview.ProxyInput.parse(host, port)) {
                    is com.zephyrgraphic.musenexus.data.webview.ProxyInput.Result.Valid ->
                        onSave(r.host, r.port)
                    is com.zephyrgraphic.musenexus.data.webview.ProxyInput.Result.Invalid ->
                        error = r.reason
                }
            }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                if (account.proxyHost != null) {
                    TextButton(onClick = onClear) { Text("Hapus Proxy") }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}

@Composable
fun PassphraseDialog(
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
                Text("File hanya berisi metadata akun (nama + email) — sesi/cookie tidak pernah diekspor.")
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Kata sandi (min. 6 karakter)") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (requireConfirm) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it },
                        label = { Text("Ulangi kata sandi") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    passphrase.length < 6 -> error = "Kata sandi minimal 6 karakter"
                    requireConfirm && confirmation != passphrase ->
                        error = "Pengulangan kata sandi tidak sama"
                    else -> onConfirm(passphrase)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
