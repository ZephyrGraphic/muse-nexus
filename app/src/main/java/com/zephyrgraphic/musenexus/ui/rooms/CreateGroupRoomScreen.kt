package com.zephyrgraphic.musenexus.ui.rooms

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.RoomMode
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusSlate
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor

/**
 * Full-screen Create Group Room page (v2.1):
 * Replaces the cramped AlertDialog that hid member selection behind the keyboard.
 * - Member selection sits right at the top and auto-selects available accounts.
 * - Sticky bottom bar with imePadding() keeps "Buat & Masuk" always visible.
 * - Inline quick-add account sheet when no accounts exist yet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateGroupRoomScreen(
    viewModel: GroupRoomsViewModel,
    onQuickAddAccount: (String, String?) -> Unit,
    onBack: () -> Unit,
    onRoomCreated: (String) -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()

    var roomName by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(RoomMode.ROUNDTABLE) }
    var maxTurns by remember { mutableIntStateOf(4) }
    var approvalGate by remember { mutableStateOf(false) }
    var commanderId by remember { mutableStateOf<String?>(null) }
    var autoSeeded by remember { mutableStateOf(false) }
    var showQuickAddSheet by remember { mutableStateOf(false) }

    val orderedIds = remember { mutableStateListOf<String>() }
    val roleByAccountId = remember { mutableStateMapOf<String, String>() }

    // Auto-select available accounts on first load (prefer online accounts, else all).
    LaunchedEffect(accounts) {
        accounts.forEach { acc ->
            if (!roleByAccountId.containsKey(acc.id) && !acc.defaultRole.isNullOrBlank()) {
                roleByAccountId[acc.id] = acc.defaultRole
            }
        }
        val validIds = accounts.map { it.id }.toSet()
        orderedIds.removeAll { it !in validIds }

        if (!autoSeeded && accounts.isNotEmpty()) {
            val preferred = accounts.filter { it.isLoggedIn }.ifEmpty { accounts }
            preferred.forEach { if (it.id !in orderedIds) orderedIds.add(it.id) }
            autoSeeded = true
        } else if (orderedIds.isEmpty() && accounts.size == 1) {
            orderedIds.add(accounts.first().id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Buat Ruang Grup A2A") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider()
                    if (orderedIds.isEmpty()) {
                        Text(
                            text = if (accounts.isEmpty()) {
                                "Belum ada akun Muse. Tambahkan minimal 1 akun di atas terlebih dahulu."
                            } else {
                                "Pilih minimal 1 akun anggota di bagian atas untuk mengaktifkan tombol."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    } else {
                        Text(
                            text = "${orderedIds.size} anggota terpilih • ${mode.label} • Maks $maxTurns ronde",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            modifier = Modifier.weight(0.38f)
                        ) { Text("Batal") }
                        Button(
                            onClick = {
                                val byId = accounts.associateBy { it.id }
                                val chosen = orderedIds.mapNotNull { id ->
                                    byId[id]?.let { acc ->
                                        acc to roleByAccountId[id]?.trim()?.ifEmpty { null }
                                    }
                                }
                                viewModel.createRoom(
                                    name = roomName.trim().ifEmpty { "Grup Muse" },
                                    mode = mode,
                                    membersWithRoles = chosen,
                                    maxAutoTurns = maxTurns,
                                    approvalGateEnabled = approvalGate,
                                    commanderAccountId = if (mode == RoomMode.COMMANDER) {
                                        commanderId?.takeIf { it in orderedIds } ?: orderedIds.firstOrNull()
                                    } else null,
                                    onCreated = onRoomCreated
                                )
                            },
                            enabled = orderedIds.isNotEmpty(),
                            modifier = Modifier.weight(0.62f)
                        ) { Text("Buat & Masuk") }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Member Selection RIGHT AT THE TOP
            item(key = "section_members_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "1. Anggota Grup (${orderedIds.size}/${accounts.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Urutan angka menentukan giliran bicara di Roundtable / Review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (accounts.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                if (orderedIds.size == accounts.size) {
                                    orderedIds.clear()
                                } else {
                                    orderedIds.clear()
                                    accounts.forEach { orderedIds.add(it.id) }
                                }
                            }
                        ) {
                            Text(if (orderedIds.size == accounts.size) "Kosongkan" else "Semua")
                        }
                    }
                }
            }

            if (accounts.isEmpty()) {
                item(key = "no_accounts_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "Belum ada akun Muse yang terdaftar",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Tambahkan akun Muse langsung di sini agar bisa segera dimasukkan ke grup.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = { showQuickAddSheet = true }) {
                                Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Tambah Akun Sekarang")
                            }
                        }
                    }
                }
            } else {
                items(accounts, key = { it.id }) { acc ->
                    val idx = orderedIds.indexOf(acc.id)
                    val selected = idx >= 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (selected) orderedIds.remove(acc.id) else orderedIds.add(acc.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = {
                                        if (selected) orderedIds.remove(acc.id) else orderedIds.add(acc.id)
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(accountColorFor(acc.displayName), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = acc.displayName.trim().firstOrNull()?.uppercase() ?: "M",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = acc.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = acc.parsedProvider().shortTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (acc.isLoggedIn) "Online" else "Belum login (tetap bisa masuk grup)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (acc.isLoggedIn) StatusEmerald else StatusSlate
                                    )
                                }
                                if (selected) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            if (selected) {
                                OutlinedTextField(
                                    value = roleByAccountId[acc.id] ?: "",
                                    onValueChange = { roleByAccountId[acc.id] = it },
                                    label = { Text("Peran ${acc.displayName} di grup (opsional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // 2. Room Name
            item(key = "section_name") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "2. Nama Ruang Grup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("Nama grup (kosong = \"Grup Muse\")") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 3. Orchestration Mode
            item(key = "section_mode") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "3. Mode Orkestrasi",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    RoomMode.entries.forEach { option ->
                        val isSelected = mode == option
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { mode = option }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        option.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        option.shortDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    if (mode == RoomMode.COMMANDER && orderedIds.isNotEmpty()) {
                        val effectiveCmdId = commanderId?.takeIf { it in orderedIds } ?: orderedIds.first()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Pilih Komandan (Pembagi Tugas & Sintesis)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val byId = accounts.associateBy { it.id }
                                    orderedIds.forEach { id ->
                                        val acc = byId[id] ?: return@forEach
                                        FilterChip(
                                            selected = effectiveCmdId == id,
                                            onClick = { commanderId = id },
                                            label = { Text("${acc.displayName} (${acc.parsedProvider().shortTag})") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Turn Limit & Approval Gate
            item(key = "section_guardrails") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "4. Kontrol Putaran & Guardrail",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Batas ronde otomatis: $maxTurns giliran",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 4, 6, 10, 15).forEach { count ->
                                FilterChip(
                                    selected = maxTurns == count,
                                    onClick = { maxTurns = count },
                                    label = { Text("$count") }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Approval Gate antar giliran", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Tinjau atau edit prompt delta sebelum diteruskan ke akun berikutnya.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = approvalGate, onCheckedChange = { approvalGate = it })
                        }
                    }
                }
            }
        }
    }

    if (showQuickAddSheet) {
        var accName by remember { mutableStateOf("") }
        var accRole by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showQuickAddSheet = false },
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
                    value = accName,
                    onValueChange = { accName = it },
                    label = { Text("Nama akun, mis. Muse Riset") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accRole,
                    onValueChange = { accRole = it },
                    label = { Text("Peran default opsional (mis. Reviewer)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onQuickAddAccount(accName, accRole.ifBlank { null })
                        showQuickAddSheet = false
                    },
                    enabled = accName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Simpan Akun") }
            }
        }
    }
}
