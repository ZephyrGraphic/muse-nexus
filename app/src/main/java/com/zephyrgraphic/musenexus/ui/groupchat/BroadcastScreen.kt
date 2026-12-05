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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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

/**
 * Broadcast runner: cycles the selected accounts through ONE visible
 * WebView (pooling rule, Advanced PRD 4.1/10: no headless WebViews).
 * For each account: attach its profile, load Muse.ai, inject the prompt,
 * then either confirm SENT or ask the user to tap send manually.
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

    Scaffold(
        topBar = { TopAppBar(title = { Text("Broadcast Group Chat") }) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (summaryMode || current == null) {
                // F-12: local notification with the broadcast outcome.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.LaunchedEffect(items.size) {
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
                    items(items, key = { it.account.id }) { item ->
                        Text("${item.account.displayName}: ${item.status}${item.note?.let { n -> " — $n" } ?: ""}")
                    }
                }
                Button(
                    onClick = { viewModel.endBroadcast(); onFinished() },
                    modifier = Modifier.padding(16.dp)
                ) { Text("Selesai") }
            } else {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Akun ${index + 1}/${items.size}: ${current.account.displayName} — ${current.status}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (index + 1).toFloat() / items.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                // Anti-bot jitter (Advanced PRD risk table): a human-like
                // random pause before each account's page load.
                var ready by remember(current.account.id) { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(current.account.id) {
                    kotlinx.coroutines.delay(kotlin.random.Random.nextLong(800, 2600))
                    ready = true
                }
                Box(modifier = Modifier.weight(1f)) {
                  if (!ready) {
                    Text("Menyiapkan akun berikutnya…", modifier = Modifier.padding(16.dp))
                  } else key(current.account.id) {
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
                                        viewModel.updateCurrent(BroadcastStatus.LOADING, "Mengirim prompt…")
                                        view?.evaluateJavascript(PromptInjector.buildScript(state.prompt)) { raw ->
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
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(onClick = {
                        if (viewModel.advance(BroadcastStatus.SKIPPED)) summaryMode = true
                    }) { Text("Lewati") }
                    Button(onClick = {
                        val doneStatus = if (current.status == BroadcastStatus.SENT)
                            BroadcastStatus.SENT else BroadcastStatus.DONE
                        if (viewModel.advance(doneStatus)) summaryMode = true
                    }) { Text("Berikutnya") }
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
