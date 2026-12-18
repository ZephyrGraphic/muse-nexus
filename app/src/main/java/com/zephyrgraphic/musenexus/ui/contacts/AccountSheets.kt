package com.zephyrgraphic.musenexus.ui.contacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.protocol.SiteAdapterPresets
import com.zephyrgraphic.musenexus.ui.theme.StatusEmerald
import com.zephyrgraphic.musenexus.ui.theme.StatusRose

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMuseAccountSheet(
    onDismiss: () -> Unit,
    onCreate: (name: String, role: String?) -> Unit
) {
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
            Text("Tambah Akun Muse · Meta", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Profil WebKit terisolasi otomatis. Mendukung Protokol Native Muse + Lightweight Direct Chat + Import Cookie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun (mis. Muse Utama)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Peran default di grup (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onCreate(name.trim(), role.trim().ifEmpty { null })
                    onDismiss()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Tambah Akun Muse") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddApiAccountSheet(
    onDismiss: () -> Unit,
    onFetchModels: (baseUrl: String, apiKey: String?, onResult: (Result<List<String>>) -> Unit) -> Unit,
    onCreate: (name: String, baseUrl: String, apiKey: String?, model: String, role: String?) -> Unit
) {
    val defaultPreset = SiteAdapterPresets.API_PRESETS.first()
    var name by remember { mutableStateOf(defaultPreset.label) }
    var baseUrl by remember { mutableStateOf(defaultPreset.baseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(defaultPreset.defaultModel) }
    var role by remember { mutableStateOf("") }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetching by remember { mutableStateOf(false) }
    var fetchNote by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Tambah OpenAI-Compatible API", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Pilih preset cepat atau isi gateway kustom:", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SiteAdapterPresets.API_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = baseUrl == preset.baseUrl,
                        onClick = {
                            name = preset.label
                            baseUrl = preset.baseUrl
                            model = preset.defaultModel
                            fetchedModels = emptyList()
                            fetchNote = null
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama tampilan akun") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("API Base URL (mis. https://api.deepseek.com/v1)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key (opsional untuk Ollama lokal)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        fetching = true
                        fetchNote = null
                        onFetchModels(baseUrl, apiKey.ifBlank { null }) { res ->
                            fetching = false
                            res.fold(
                                onSuccess = { list ->
                                    fetchedModels = list
                                    fetchNote = "${list.size} model ditemukan"
                                    if (model.isBlank() && list.isNotEmpty()) model = list.first()
                                },
                                onFailure = { err ->
                                    fetchNote = "Gagal: ${err.message}"
                                }
                            )
                        }
                    },
                    enabled = baseUrl.isNotBlank() && !fetching
                ) {
                    if (fetching) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Ambil Model")
                    }
                }
            }
            fetchNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (note.startsWith("Gagal")) StatusRose else StatusEmerald
                )
            }
            if (fetchedModels.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fetchedModels.take(12).forEach { m ->
                        AssistChip(
                            onClick = { model = m },
                            label = { Text(m) }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("System Prompt / Peran default (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onCreate(
                        name.trim(),
                        baseUrl.trim(),
                        apiKey.trim().ifEmpty { null },
                        model.trim().ifEmpty { "gpt-4o-mini" },
                        role.trim().ifEmpty { null }
                    )
                    onDismiss()
                },
                enabled = name.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Simpan Akun API") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddCustomSiteAccountSheet(
    onDismiss: () -> Unit,
    onCreate: (name: String, siteUrl: String, role: String?) -> Unit
) {
    val first = SiteAdapterPresets.CUSTOM_SITE_PRESETS.first()
    var name by remember { mutableStateOf(first.label) }
    var siteUrl by remember { mutableStateOf(first.url) }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Tambah Situs AI Terisolasi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Setiap situs berjalan di profil cookie & storage terpisah dan siap gabung Grup A2A.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SiteAdapterPresets.CUSTOM_SITE_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = siteUrl == preset.url,
                        onClick = {
                            name = preset.label
                            siteUrl = preset.url
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama akun (mis. ChatGPT Kerja)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = siteUrl,
                onValueChange = { siteUrl = it },
                label = { Text("URL Situs (https://...)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Peran default di grup (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onCreate(name.trim(), siteUrl.trim(), role.trim().ifEmpty { null })
                    onDismiss()
                },
                enabled = name.isNotBlank() && siteUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Tambah Situs Kustom") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieImportBottomSheet(
    account: AccountEntity,
    onExportCookies: () -> String,
    onImportCookies: (raw: String, onDone: (Int, List<String>) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var rawText by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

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
                "Import / Salin Cookie — ${account.displayName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Mendukung format Netscape cookies.txt, JSON Cookie array, maupun header Cookie mentah. Domain otomatis disaring ke host akun.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val clip = clipboard.getText()?.text.orEmpty()
                        if (clip.isNotBlank()) rawText = clip
                        else feedback = "Clipboard kosong"
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tempel")
                }
                OutlinedButton(
                    onClick = {
                        val exported = onExportCookies()
                        if (exported.isNotBlank()) {
                            clipboard.setText(AnnotatedString(exported))
                            feedback = "Cookie akun berhasil disalin ke clipboard (${exported.length} karakter)."
                        } else {
                            feedback = "Belum ada cookie sesi di profil ini."
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salin Cookie")
                }
            }
            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                label = { Text("Tempel cookies.txt / JSON / Cookie: ...") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            feedback?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
            }
            Button(
                onClick = {
                    onImportCookies(rawText) { count, domains ->
                        feedback = if (count > 0) {
                            "Berhasil mengimpor $count cookie (${domains.joinToString(", ")}). Cek status dijalankan."
                        } else {
                            "Tidak ada cookie valid yang cocok dengan domain akun ini."
                        }
                    }
                },
                enabled = rawText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Impor & Sinkronkan Sesi") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountConfigBottomSheet(
    account: AccountEntity,
    proxyPools: List<ProxyPoolEntity>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onUpdateRole: (String?) -> Unit,
    onToggleLightweight: (Boolean) -> Unit,
    onToggleNotify: (Boolean) -> Unit,
    onSaveAdvancedProxy: (poolId: String?, urlOverride: String?) -> Unit,
    onRotateIp: () -> Unit,
    onUpdateApi: (baseUrl: String, apiKey: String?, model: String) -> Unit,
    onUpdateSiteUrl: (String) -> Unit,
    onLogout: () -> Unit,
    onDelete: () -> Unit
) {
    val provider = account.parsedProvider()
    var name by remember(account.id) { mutableStateOf(account.displayName) }
    var role by remember(account.id) { mutableStateOf(account.defaultRole.orEmpty()) }
    var selectedPoolId by remember(account.id) { mutableStateOf(account.proxyPoolId) }
    var proxyOverride by remember(account.id) { mutableStateOf(account.proxyUrlOverride.orEmpty()) }
    var apiBase by remember(account.id) { mutableStateOf(account.apiBaseUrl.orEmpty()) }
    var apiKey by remember(account.id) { mutableStateOf(account.apiKey.orEmpty()) }
    var apiModel by remember(account.id) { mutableStateOf(account.apiModel.orEmpty()) }
    var siteUrl by remember(account.id) { mutableStateOf(account.siteUrl.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Konfigurasi — ${account.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) { Text("Tutup") }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama tampilan") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Peran default di grup") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (provider == ProviderType.MUSE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lightweight Direct Chat (Native)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Ketuk akun langsung masuk chat native super ringan (bisa pindah ke WebView kapan saja).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = account.lightweightMode, onCheckedChange = onToggleLightweight)
                }
            }

            if (provider == ProviderType.OPENAI_API) {
                HorizontalDivider()
                Text("Konfigurasi OpenAI API", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = apiBase,
                    onValueChange = { apiBase = it },
                    label = { Text("API Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiModel,
                    onValueChange = { apiModel = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (provider == ProviderType.CUSTOM_SITE) {
                HorizontalDivider()
                OutlinedTextField(
                    value = siteUrl,
                    onValueChange = { siteUrl = it },
                    label = { Text("URL Situs") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()
            Text("Router Proxy & Rotasi IP", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                    selected = selectedPoolId == null,
                    onClick = { selectedPoolId = null },
                    label = { Text("Langsung (Tanpa Pool)") }
                )
                proxyPools.forEach { pool ->
                    FilterChip(
                        selected = selectedPoolId == pool.id,
                        onClick = { selectedPoolId = pool.id },
                        label = { Text(pool.name) }
                    )
                }
            }
            OutlinedTextField(
                value = proxyOverride,
                onValueChange = { proxyOverride = it },
                label = { Text("Override URL Proxy (http/socks5, opsional)") },
                placeholder = { Text("socks5://user:{session}@host:1080") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = onRotateIp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ganti IP Sesi Sekarang (Salt: ${account.proxySessionSalt ?: "-"})")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notifikasi selesai untuk akun ini", modifier = Modifier.weight(1f))
                Switch(checked = account.notifyEnabled, onCheckedChange = onToggleNotify)
            }

            Button(
                onClick = {
                    if (name.isNotBlank() && name.trim() != account.displayName) onRename(name.trim())
                    onUpdateRole(role.trim().ifEmpty { null })
                    onSaveAdvancedProxy(selectedPoolId, proxyOverride.trim().ifEmpty { null })
                    if (provider == ProviderType.OPENAI_API && apiBase.isNotBlank()) {
                        onUpdateApi(apiBase, apiKey.ifBlank { null }, apiModel.ifBlank { "gpt-4o-mini" })
                    } else if (provider == ProviderType.CUSTOM_SITE && siteUrl.isNotBlank()) {
                        onUpdateSiteUrl(siteUrl)
                    }
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Simpan Perubahan") }

            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (provider != ProviderType.OPENAI_API) {
                    OutlinedButton(
                        onClick = { onLogout(); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Logout Sesi")
                    }
                }
                OutlinedButton(
                    onClick = { onDelete(); onDismiss() },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusRose)
                    Spacer(Modifier.width(6.dp))
                    Text("Hapus Akun", color = StatusRose)
                }
            }
        }
    }
}
