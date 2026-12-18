package com.zephyrgraphic.musenexus.ui.direct

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zephyrgraphic.musenexus.data.local.DirectMessageEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.ui.components.MarkdownMessageText
import com.zephyrgraphic.musenexus.ui.theme.StatusAmber
import com.zephyrgraphic.musenexus.ui.theme.StatusRose
import com.zephyrgraphic.musenexus.ui.theme.accountColorFor

/**
 * Full-screen Lightweight Native Direct Chat (⚡) per account (v3.0).
 * Streams Muse Native Noise_XX or OpenAI-Compatible API replies directly
 * with Markdown + Code Block rendering and 1-tap switch to full WebView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectChatScreen(
    accountId: String,
    viewModel: DirectChatViewModel,
    onBack: () -> Unit,
    onSwitchToWebView: (String) -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()
    val account = remember(accounts, accountId) { accounts.firstOrNull { it.id == accountId } }
    val messages by remember(accountId) { viewModel.observeMessages(accountId) }.collectAsState(initial = emptyList())
    val isSending by viewModel.isSending.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()

    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (account == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Akun tidak ditemukan")
        }
        return
    }

    val provider = account.parsedProvider()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(accountColorFor(account.displayName), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = account.displayName.trim().firstOrNull()?.uppercase() ?: "M",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(account.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusAmber)
                            }
                            Text(
                                text = when (provider) {
                                    ProviderType.OPENAI_API -> "API • ${account.apiModel ?: "Model"}"
                                    ProviderType.MUSE -> listOfNotNull(
                                        "Native Muse",
                                        account.quotaPercent?.let { "Sisa $it%" }
                                    ).joinToString(" • ")
                                    ProviderType.CUSTOM_SITE -> "Direct Web • ${account.siteUrl.orEmpty()}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    if (provider != ProviderType.OPENAI_API) {
                        IconButton(onClick = { onSwitchToWebView(account.id) }) {
                            Icon(Icons.Filled.Language, contentDescription = "Buka WebView")
                        }
                    }
                    IconButton(onClick = { viewModel.clearChat(account.id) }) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Bersihkan chat")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            statusBanner?.let { status ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(36.dp), tint = StatusAmber)
                        Text(
                            "Lightweight Direct Chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (provider == ProviderType.MUSE) {
                                "Chat langsung lewat Protokol Native Muse (Noise_XX) tanpa beban DOM WebView. Jika perlu login/verifikasi, ketuk ikon globe di kanan atas."
                            } else {
                                "Streaming langsung lewat OpenAI-Compatible API melalui proxy akun ini."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        DirectBubble(message = msg)
                    }
                }
            }

            // Input bar
            Surface(
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Kirim pesan ke ${account.displayName}...") },
                        maxLines = 5,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSending) {
                        FilledIconButton(onClick = { viewModel.stopGenerating() }) {
                            Icon(Icons.Filled.Stop, contentDescription = "Hentikan")
                        }
                    } else {
                        FilledIconButton(
                            onClick = {
                                val text = draft.trim()
                                if (text.isNotEmpty()) {
                                    draft = ""
                                    viewModel.sendMessage(account, text)
                                }
                            },
                            enabled = draft.isNotBlank()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectBubble(message: DirectMessageEntity) {
    val isUser = message.role == "USER"
    val status = message.parsedStatus()
    val containerColor = when {
        isUser -> MaterialTheme.colorScheme.primaryContainer
        status == MessageStatus.FAILED || status == MessageStatus.NEEDS_MANUAL -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = containerColor,
            border = if (isUser) null else BorderStroke(
                1.dp,
                if (status == MessageStatus.FAILED) StatusRose else MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.widthIn(max = 330.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isUser) {
                    Text(message.content, style = MaterialTheme.typography.bodyMedium)
                } else {
                    MarkdownMessageText(text = message.content)
                    if (status == MessageStatus.SENDING || status == MessageStatus.STREAMING) {
                        Text(
                            text = if (status == MessageStatus.SENDING) "Menghubungkan..." else "Mengetik...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
