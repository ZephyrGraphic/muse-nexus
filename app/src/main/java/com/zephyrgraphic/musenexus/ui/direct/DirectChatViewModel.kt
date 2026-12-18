package com.zephyrgraphic.musenexus.ui.direct

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.DirectMessageEntity
import com.zephyrgraphic.musenexus.data.local.MessageStatus
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.repository.DirectChatRepository
import com.zephyrgraphic.musenexus.engine.AccountRuntimeRegistry
import com.zephyrgraphic.musenexus.engine.AccountRuntimeState
import com.zephyrgraphic.musenexus.engine.TurnDeliveryResult
import com.zephyrgraphic.musenexus.engine.UnifiedAccountExecutor
import com.zephyrgraphic.musenexus.protocol.OpenAiApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for Lightweight Native Direct Chat (⚡) per account (v3.0).
 * Runs Muse Native Noise protocol or OpenAI-Compatible API directly without
 * requiring a visible WebView, with persistent Room message history.
 */
@HiltViewModel
class DirectChatViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val directChatRepository: DirectChatRepository,
    private val unifiedExecutor: UnifiedAccountExecutor,
    runtimeRegistry: AccountRuntimeRegistry
) : ViewModel() {

    val accounts: StateFlow<List<AccountEntity>> = accountRepository.getAllAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val runtimeStates: StateFlow<Map<String, AccountRuntimeState>> = runtimeRegistry.states

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var sendJob: Job? = null

    fun observeMessages(accountId: String): Flow<List<DirectMessageEntity>> =
        directChatRepository.observeMessages(accountId)

    fun sendMessage(account: AccountEntity, rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isSending.value) return

        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            _isSending.value = true
            _statusBanner.value = "Menghubungkan ke ${account.displayName}..."
            accountRepository.updateLastUsed(account.id, System.currentTimeMillis())

            directChatRepository.appendMessage(
                accountId = account.id,
                role = "USER",
                content = text,
                status = MessageStatus.DONE
            )

            val historyRows = directChatRepository.getMessagesOnce(account.id)
                .filter { it.role == "USER" || it.role == "ASSISTANT" }
                .takeLast(14)
                .map {
                    OpenAiApiClient.ChatMessage(
                        role = if (it.role == "USER") "user" else "assistant",
                        content = it.content
                    )
                }

            val assistantMsgId = directChatRepository.appendMessage(
                accountId = account.id,
                role = "ASSISTANT",
                content = "Mengetik...",
                status = MessageStatus.SENDING
            )

            try {
                val res = unifiedExecutor.executeDirectChat(
                    account = account,
                    prompt = text,
                    recentHistory = historyRows,
                    onStreamingChunk = { partial ->
                        viewModelScope.launch {
                            directChatRepository.updateMessage(assistantMsgId, partial, MessageStatus.STREAMING)
                        }
                    },
                    onStatus = { statusText ->
                        _statusBanner.value = statusText
                    }
                )
                when (res) {
                    is TurnDeliveryResult.Replied -> {
                        directChatRepository.updateMessage(assistantMsgId, res.text, MessageStatus.DONE)
                        _statusBanner.value = null
                    }
                    is TurnDeliveryResult.RateLimited -> {
                        directChatRepository.updateMessage(
                            assistantMsgId,
                            "Rate limit / kuota tercapai: ${res.detail}",
                            MessageStatus.FAILED
                        )
                        _statusBanner.value = res.detail
                    }
                    is TurnDeliveryResult.NeedsManual -> {
                        directChatRepository.updateMessage(
                            assistantMsgId,
                            res.partialText ?: res.reason,
                            MessageStatus.NEEDS_MANUAL
                        )
                        _statusBanner.value = res.reason
                    }
                    is TurnDeliveryResult.Failed -> {
                        directChatRepository.updateMessage(
                            assistantMsgId,
                            "Gagal: ${res.reason}",
                            MessageStatus.FAILED
                        )
                        _statusBanner.value = res.reason
                    }
                }
            } finally {
                _isSending.value = false
            }
        }
    }

    fun stopGenerating() {
        sendJob?.cancel()
        _isSending.value = false
        _statusBanner.value = "Dihentikan"
    }

    fun clearChat(accountId: String) {
        viewModelScope.launch {
            directChatRepository.clearConversation(accountId)
            _statusBanner.value = null
        }
    }
}
