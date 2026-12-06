package com.zephyrgraphic.musenexus.ui.groupchat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity

private data class GroupModeOption(
    val mode: GroupMode,
    val label: String,
    val description: String,
    val icon: ImageVector
)

private val GroupModeOptions = listOf(
    GroupModeOption(
        mode = GroupMode.BROADCAST,
        label = "Broadcast",
        description = "Satu prompt ke semua agen",
        icon = Icons.Filled.Campaign
    ),
    GroupModeOption(
        mode = GroupMode.RELAY,
        label = "Relay",
        description = "Estafet: jawaban agen diteruskan ke agen berikutnya",
        icon = Icons.Filled.DoubleArrow
    ),
    GroupModeOption(
        mode = GroupMode.POOL,
        label = "Pool",
        description = "Banyak prompt dibagikan ke semua agen",
        icon = Icons.Filled.Layers
    )
)

/**
 * F-07 Group Chat setup: pick mode (Broadcast / Relay / Pool), pick accounts,
 * compose prompt(s), then start execution in BroadcastScreen (one visible WebView
 * at a time, per the WebView pooling rule).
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
    var searchQuery by remember { mutableStateOf("") }

    val orderedSelected = remember(accounts, state.selectedIds, state.selectedOrder) {
        val byId = accounts.associateBy { it.id }
        val ordered = state.selectedOrder.mapNotNull { id ->
            if (id in state.selectedIds) byId[id] else null
        }
        val seen = ordered.mapTo(mutableSetOf()) { it.id }
        val extras = accounts.filter { it.id in state.selectedIds && it.id !in seen }
        ordered + extras
    }
    val selectedOrderIndex = remember(orderedSelected) {
        orderedSelected.mapIndexed { idx, acc -> acc.id to (idx + 1) }.toMap()
    }
    val selectedCount = orderedSelected.size
    val poolPromptCount = remember(state.poolPrompts) {
        PoolDistributor.parsePrompts(state.poolPrompts).size
    }
    val filteredAccounts = remember(accounts, searchQuery) {
        if (searchQuery.isBlank()) {
            accounts
        } else {
            accounts.filter { account ->
                account.displayName.contains(searchQuery, ignoreCase = true) ||
                    (account.email?.contains(searchQuery, ignoreCase = true) == true)
            }
        }
    }

    val canStart = when (state.mode) {
        GroupMode.BROADCAST -> selectedCount > 0 && state.prompt.isNotBlank()
        GroupMode.RELAY -> selectedCount > 0 && state.prompt.isNotBlank()
        GroupMode.POOL -> selectedCount > 0 && poolPromptCount > 0
    }
    val actionLabel = when (state.mode) {
        GroupMode.BROADCAST -> "Kirim ke $selectedCount agen terpilih"
        GroupMode.RELAY -> "Mulai Relay ($selectedCount agen)"
        GroupMode.POOL -> "Mulai Pool ($poolPromptCount prompt)"
    }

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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GroupModeSelector(
                selectedMode = state.mode,
                onSelectMode = { viewModel.setMode(it) }
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Pilih akun tujuan ($selectedCount dipilih)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { viewModel.selectAll(accounts) }) {
                    Text("Semua")
                }
                TextButton(onClick = { viewModel.clearSelection() }) {
                    Text("Bersihkan")
                }
            }

            if (accounts.size > 4) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Cari akun") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (accounts.isEmpty()) {
                Text(
                    text = "Belum ada akun. Tambah akun dulu dari Dashboard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (filteredAccounts.isEmpty()) {
                Text(
                    text = "Tidak ada akun yang cocok dengan \"$searchQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(filteredAccounts, key = { it.id }) { account ->
                        val isSelected = account.id in state.selectedIds
                        val relayOrder = if (state.mode == GroupMode.RELAY) {
                            selectedOrderIndex[account.id]
                        } else {
                            null
                        }
                        ListItem(
                            modifier = Modifier.clickable { viewModel.toggleSelection(account.id) },
                            headlineContent = { Text(account.displayName) },
                            supportingContent = {
                                Text(if (account.isLoggedIn) "● Online" else "○ Offline / belum login")
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { viewModel.toggleSelection(account.id) }
                                )
                            },
                            trailingContent = if (relayOrder != null) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .background(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = relayOrder.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            when (state.mode) {
                GroupMode.BROADCAST -> {
                    OutlinedTextField(
                        value = state.prompt,
                        onValueChange = { viewModel.setPrompt(it) },
                        label = { Text("Prompt untuk semua agen terpilih") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }

                GroupMode.RELAY -> {
                    RelayChainPreview(orderedAccounts = orderedSelected)
                    OutlinedTextField(
                        value = state.prompt,
                        onValueChange = { viewModel.setPrompt(it) },
                        label = { Text("Prompt tugas awal estafet") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }

                GroupMode.POOL -> {
                    OutlinedTextField(
                        value = state.poolPrompts,
                        onValueChange = { viewModel.setPoolPrompts(it) },
                        label = { Text("Satu prompt per baris") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 5,
                        maxLines = 8
                    )
                    Text(
                        text = "$poolPromptCount prompt akan dibagikan ke $selectedCount agen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = {
                    when (state.mode) {
                        GroupMode.BROADCAST -> viewModel.startBroadcast(accounts)
                        GroupMode.RELAY -> viewModel.startRelay(accounts)
                        GroupMode.POOL -> viewModel.startPool(accounts)
                    }
                    onStartBroadcast()
                },
                enabled = canStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel)
            }

            Text(
                text = "Pengiriman berjalan satu per satu di WebView yang terlihat (bukan headless). " +
                    "Kalau tombol kirim di halaman tidak ditemukan, kamu akan diminta mengetuknya manual per akun. " +
                    "Balasan dibaca di dalam masing-masing akun.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupModeSelector(
    selectedMode: GroupMode,
    onSelectMode: (GroupMode) -> Unit
) {
    val activeOption = GroupModeOptions.first { it.mode == selectedMode }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            GroupModeOptions.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option.mode == selectedMode,
                    onClick = { onSelectMode(option.mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = GroupModeOptions.size
                    ),
                    icon = {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            modifier = Modifier.size(SegmentedButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = option.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
        Text(
            text = activeOption.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RelayChainPreview(orderedAccounts: List<AccountEntity>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (orderedAccounts.isNotEmpty()) {
            val chainText = orderedAccounts
                .mapIndexed { idx, acc -> "${idx + 1}. ${acc.displayName}" }
                .joinToString(" → ")
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Pratinjau rantai estafet",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = chainText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (orderedAccounts.size < 2) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = "Relay butuh minimal 2 agen agar estafetnya terasa",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
