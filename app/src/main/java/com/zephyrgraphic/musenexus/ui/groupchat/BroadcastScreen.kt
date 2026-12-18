package com.zephyrgraphic.musenexus.ui.groupchat

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Broadcast / Relay / Pool runner: cycles the queued items through ONE visible
 * WebView (pooling rule, Advanced PRD 4.1/10: no headless WebViews).
 * For each item: attach its account profile, load Muse.ai, inject item.promptText,
 * then confirm SENT (and in RELAY mode capture the reply for the next agent) or
 * fall back to manual user action.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BroadcastScreen(
    viewModel: GroupChatViewModel,
    onFinished: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val items = state.broadcastItems
    val index = state.broadcastIndex
    val current = items.getOrNull(index)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var summaryMode by remember { mutableStateOf(false) }

    val topBarTitle = when (state.mode) {
        GroupMode.BROADCAST -> "Broadcast Group Chat"
        GroupMode.RELAY -> "Relay Antar-Agen"
        GroupMode.POOL -> "Pool Kapasitas Agen"
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(topBarTitle) }) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (summaryMode || current == null) {
                // F-12: local notification with the broadcast outcome.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                LaunchedEffect(items.size) {
                    if (items.isNotEmpty()) {
                        com.zephyrgraphic.musenexus.data.notify.NotificationHelper
                            .notifyBroadcastFinished(
                                ctx,
                                lines = items.filter { it.account.notifyEnabled }.map {
                                    "${it.account.displayName}: ${it.status}"
                                },
                                sent = items.count { it.status == BroadcastStatus.SENT },
                                manual = items.count { it.status == BroadcastStatus.NEEDS_MANUAL },
                                failed = items.count { it.status == BroadcastStatus.FAILED }
                            )
                    }
                }
                Text(
                    "Ringkasan pengiriman:",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp)
                )
                LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    itemsIndexed(items, key = { idx, item -> "${idx}_${item.account.id}" }) { _, item ->
                        Text("${item.account.displayName}: ${item.status}${item.note?.let { n -> " — $n" } ?: ""}")
                    }
                    if (state.mode == GroupMode.RELAY && state.relayReplies.isNotEmpty()) {
                        item(key = "relay_replies_header") {
                            Text(
                                "Balasan Relay:",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                            )
                        }
                        items(state.relayReplies, key = { "reply_${it.accountId}" }) { reply ->
                            val snippet = if (reply.text.length > 120) {
                                reply.text.take(120) + "…"
                            } else {
                                reply.text
                            }
                            Text(
                                "${reply.accountName}: $snippet",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                    }
                }
                Button(
                    onClick = { viewModel.endBroadcast(); onFinished() },
                    modifier = Modifier.padding(16.dp)
                ) { Text("Selesai") }
            } else {
                val itemKey = "${index}_${current.account.id}"
                val isRelay = state.mode == GroupMode.RELAY

                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Akun ${index + 1}/${items.size}: ${current.account.displayName} — ${current.status}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (state.mode == GroupMode.POOL && current.promptText.isNotBlank()) {
                        val shortPrompt = if (current.promptText.length > 60) {
                            current.promptText.take(60) + "…"
                        } else {
                            current.promptText
                        }
                        Text(
                            "Prompt: $shortPrompt",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (index + 1).toFloat() / items.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }

                // Anti-bot jitter (Advanced PRD risk table): a human-like
                // random pause before each account's page load.
                var ready by remember(itemKey) { mutableStateOf(false) }
                LaunchedEffect(itemKey) {
                    delay(kotlin.random.Random.nextLong(800, 2600))
                    ready = true
                }

                // Relay reply capture state (scoped to the active item).
                var capturedReply by remember(itemKey) { mutableStateOf<String?>(null) }
                var pollingReply by remember(itemKey) { mutableStateOf(false) }
                var pollAttempt by remember(itemKey) { mutableStateOf(0) }
                var manualReplyText by remember(itemKey) { mutableStateOf("") }
                var manualRelayFallback by remember(itemKey) { mutableStateOf(false) }

                LaunchedEffect(itemKey, current.status, isRelay) {
                    if (!isRelay || current.status != BroadcastStatus.SENT || capturedReply != null) {
                        return@LaunchedEffect
                    }
                    pollingReply = true
                    manualRelayFallback = false
                    var lastFound: String? = null
                    val script = ReplyExtractor.buildExtractScript(current.promptText)
                    for (attempt in 1..40) {
                        pollAttempt = attempt
                        delay(3000L)
                        val wv = webViewRef ?: continue
                        val raw = suspendCancellableCoroutine<String?> { cont ->
                            wv.evaluateJavascript(script) { result ->
                                if (cont.isActive) cont.resume(result)
                            }
                        }
                        when (val parsed = ReplyExtractor.parseResult(raw)) {
                            is ExtractResult.Found -> {
                                if (parsed.text.isNotBlank() && parsed.text == lastFound) {
                                    capturedReply = parsed.text
                                    pollingReply = false
                                    viewModel.recordRelayReply(parsed.text)
                                    return@LaunchedEffect
                                }
                                lastFound = parsed.text
                            }
                            ExtractResult.Waiting -> {
                                lastFound = null
                            }
                        }
                    }
                    pollingReply = false
                    manualRelayFallback = true
                    viewModel.updateCurrent(
                        BroadcastStatus.NEEDS_MANUAL,
                        "Balasan tidak tertangkap otomatis — tempel balasan agen ini lalu Lanjut Relay"
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (!ready) {
                        Text("Menyiapkan akun berikutnya…", modifier = Modifier.padding(16.dp))
                    } else key(itemKey) {
                        val effectivePrompt = current.promptText
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                WebView(context).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    ProfileManager.attachProfile(this, current.account.profileId)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            val itemStatus = viewModel.uiState.value.broadcastItems
                                                .getOrNull(index)?.status
                                            if (itemStatus == BroadcastStatus.SENT) return
                                            viewModel.updateCurrent(BroadcastStatus.LOADING, "Mengirim prompt…")
                                            view?.evaluateJavascript(PromptInjector.buildScript(effectivePrompt)) { raw ->
                                                when (PromptInjector.parseResult(raw)) {
                                                    InjectionResult.SENT ->
                                                        viewModel.updateCurrent(BroadcastStatus.SENT, "Prompt terkirim otomatis")
                                                    InjectionResult.FILLED_NO_BUTTON ->
                                                        viewModel.updateCurrent(BroadcastStatus.NEEDS_MANUAL, "Prompt terisi — ketuk tombol kirim di halaman, lalu Berikutnya")
                                                    InjectionResult.NOT_FOUND ->
                                                        viewModel.updateCurrent(BroadcastStatus.NEEDS_MANUAL, "Kolom chat tidak ditemukan — ketik/kirim manual, lalu Berikutnya")
                                                    else ->
                                                        viewModel.updateCurrent(BroadcastStatus.NEEDS_MANUAL, "Otomatisasi tidak pasti — periksa halaman, lalu Berikutnya")
                                                }
                                            }
                                        }
                                    }
                                    webViewRef = this
                                    loadUrl(ProfileManager.MUSE_URL)
                                }
                            },
                            onRelease = { it.destroy() }
                        )
                    }
                }

                if (isRelay) {
                    when {
                        pollingReply -> {
                            Text(
                                "Menangkap balasan agen… ($pollAttempt/40)",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                        capturedReply != null -> {
                            val preview = capturedReply.orEmpty().let {
                                if (it.length > 160) it.take(160) + "…" else it
                            }
                            Text(
                                "Balasan tertangkap: $preview",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                        manualRelayFallback || current.status == BroadcastStatus.NEEDS_MANUAL -> {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                current.note?.let { note ->
                                    Text(note, style = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedTextField(
                                    value = manualReplyText,
                                    onValueChange = { manualReplyText = it },
                                    label = { Text("Tempel balasan agen ini") },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 2,
                                    maxLines = 4
                                )
                                Button(
                                    onClick = {
                                        viewModel.recordRelayReply(manualReplyText)
                                        if (viewModel.advance(BroadcastStatus.DONE)) summaryMode = true
                                    },
                                    enabled = manualReplyText.isNotBlank()
                                ) { Text("Lanjut Relay") }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(onClick = {
                        if (viewModel.advance(BroadcastStatus.SKIPPED)) summaryMode = true
                    }) { Text("Lewati") }
                    Button(
                        onClick = {
                            val doneStatus = if (current.status == BroadcastStatus.SENT)
                                BroadcastStatus.SENT else BroadcastStatus.DONE
                            if (viewModel.advance(doneStatus)) summaryMode = true
                        },
                        enabled = !isRelay || capturedReply != null
                    ) { Text("Berikutnya") }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }
}
