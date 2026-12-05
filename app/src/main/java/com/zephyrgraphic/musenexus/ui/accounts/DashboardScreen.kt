package com.zephyrgraphic.musenexus.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
    var showLockSettings by remember { mutableStateOf(false) }
    var showThemeSettings by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    val settingsViewModel: com.zephyrgraphic.musenexus.ui.lock.SettingsViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()
    val biometricEnabled by settingsViewModel.biometricLockEnabled.collectAsState()
    val themeMode by settingsViewModel.themeMode.collectAsState()
    val dynamicColor by settingsViewModel.dynamicColor.collectAsState()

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
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Tambah Akun")
            }
        }
    ) { padding ->
        if (state.accounts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Belum ada akun.\nTekan + untuk menambah akun Muse.ai pertama.",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.accounts, key = { it.id }) { account ->
                    AccountCard(
                        account = account,
                        onClick = {
                            viewModel.switchAccount(account.id)
                            onOpenAccount(account)
                        },
                        onDelete = { accountToDelete = account },
                        onRename = { accountToRename = account },
                        onLogout = { accountToLogout = account }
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
    onLogout: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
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
            }
            TextButton(onClick = onClick) { Text("Switch") }
            if (account.isLoggedIn) {
                IconButton(onClick = onLogout) {
                    Icon(Icons.Filled.Logout, contentDescription = "Logout akun")
                }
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
