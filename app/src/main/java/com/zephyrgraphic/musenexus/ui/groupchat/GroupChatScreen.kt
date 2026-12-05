package com.zephyrgraphic.musenexus.ui.groupchat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity

/**
 * F-07 Group Chat setup: pick accounts, write one prompt, start broadcast.
 * Sending itself happens in BroadcastScreen (one visible WebView at a time,
 * per the WebView pooling rule); replies are read inside each account.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChatScreen(
    accounts: List<AccountEntity>,
    viewModel: GroupChatViewModel,
    onBack: () -> Unit,
    onStartBroadcast: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val canSend = state.selectedIds.isNotEmpty() && state.prompt.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Group Chat") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Pilih akun tujuan (${state.selectedIds.size} dipilih)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(onClick = { viewModel.selectAll(accounts) }) {
                    Text("Semua")
                }
                androidx.compose.material3.TextButton(onClick = { viewModel.clearSelection() }) {
                    Text("Bersihkan")
                }
            }
            if (accounts.isEmpty()) {
                Text("Belum ada akun. Tambah akun dulu dari Dashboard.")
            } else {
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(accounts, key = { it.id }) { account ->
                        ListItem(
                            headlineContent = { Text(account.displayName) },
                            supportingContent = {
                                Text(if (account.isLoggedIn) "● Online" else "○ Offline / belum login")
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = account.id in state.selectedIds,
                                    onCheckedChange = { viewModel.toggleSelection(account.id) }
                                )
                            }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = state.prompt,
                onValueChange = { viewModel.setPrompt(it) },
                label = { Text("Prompt untuk semua akun terpilih") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            Button(
                onClick = {
                    viewModel.startBroadcast(accounts)
                    onStartBroadcast()
                },
                enabled = canSend,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Kirim ke ${state.selectedIds.size} akun") }
            Text(
                "Pengiriman berjalan satu per satu di WebView yang terlihat (bukan headless). " +
                    "Kalau tombol kirim di halaman tidak ditemukan, kamu akan diminta mengetuknya manual per akun. " +
                    "Balasan dibaca di dalam masing-masing akun.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
