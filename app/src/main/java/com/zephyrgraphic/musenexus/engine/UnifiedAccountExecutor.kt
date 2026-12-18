package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
import com.zephyrgraphic.musenexus.protocol.CookieStoreBridge
import com.zephyrgraphic.musenexus.protocol.MuseProtocolClient
import com.zephyrgraphic.musenexus.protocol.OpenAiApiClient
import com.zephyrgraphic.musenexus.protocol.ProtocolOutcome
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified Multi-Provider Execution Router (v3.0):
 * - OPENAI_API -> Direct OkHttp streaming via [OpenAiApiClient] (true per-account proxy)
 * - MUSE (when native protocol enabled) -> [MuseProtocolClient] over Noise_XX WebSocket
 *   with automatic transparent fallback to [WarmWebViewPool] if CVM/gateway demands WebView
 * - CUSTOM_SITE (or MUSE fallback) -> Isolated [WarmWebViewPool] with verified site selectors
 */
@Singleton
class UnifiedAccountExecutor @Inject constructor(
    private val museProtocolClient: MuseProtocolClient,
    private val openAiApiClient: OpenAiApiClient,
    private val warmPool: WarmWebViewPool,
    private val proxyPoolRepository: ProxyPoolRepository,
    private val settingsStore: SettingsStore,
    private val runtimeRegistry: AccountRuntimeRegistry
) {
    /** Execute a single turn inside a Group Room across any supported provider. */
    suspend fun executeGroupTurn(
        account: AccountEntity,
        roomId: String,
        roomName: String,
        prompt: String,
        targetThreadUrl: String?,
        systemPrompt: String? = null,
        onStreamingChunk: (String) -> Unit,
        onThreadUrlCaptured: (String) -> Unit
    ): TurnDeliveryResult {
        val poolsById = proxyPoolRepository.getPoolsMapOnce()
        val resolvedProxy = ProxyPoolResolver.resolveForAccount(account, poolsById)

        return when (account.parsedProvider()) {
            ProviderType.OPENAI_API -> executeOpenAiTurn(
                account = account,
                roomId = roomId,
                roomName = roomName,
                systemPrompt = systemPrompt ?: account.defaultRole,
                history = listOf(OpenAiApiClient.ChatMessage("user", prompt)),
                proxy = resolvedProxy,
                onStreamingChunk = onStreamingChunk
            )

            ProviderType.MUSE -> {
                if (settingsStore.protocolAccelEnabled.value) {
                    val cookieHeader = CookieStoreBridge.exportCookieHeader(account)
                    if (cookieHeader.isNotBlank()) {
                        runtimeRegistry.update(account.id) {
                            it.copy(
                                status = RuntimeStatus.IN_GROUP_TURN,
                                activeRoomId = roomId,
                                activeRoomName = roomName,
                                liveSnippet = "Protokol Native Muse...",
                                errorNote = null
                            )
                        }
                        val outcome = try {
                            museProtocolClient.sendAndStreamReply(
                            cookieHeader = cookieHeader,
                            proxy = resolvedProxy,
                            prompt = prompt,
                            autoApproveEnabled = settingsStore.autoApproveSafeEnabled.value,
                            onChunk = { partial ->
                                runtimeRegistry.update(account.id) {
                                    it.copy(
                                        status = RuntimeStatus.STREAMING,
                                        liveSnippet = partial.takeLast(140)
                                    )
                                }
                                onStreamingChunk(partial)
                            },
                            onStatus = { statusText ->
                                runtimeRegistry.update(account.id) {
                                    it.copy(liveSnippet = statusText)
                                }
                            }
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Exception protokol tak terduga tidak boleh crash /
                            // meninggalkan registry STREAMING: jatuh ke WebView.
                            ProtocolOutcome.FallbackWebView(e.message ?: "Protokol native gagal")
                        }
                        when (outcome) {
                            is ProtocolOutcome.Ok -> {
                                runtimeRegistry.update(account.id) {
                                    it.copy(
                                        status = RuntimeStatus.ONLINE_IDLE,
                                        activeRoomId = null,
                                        activeRoomName = null,
                                        liveSnippet = outcome.value.take(120),
                                        errorNote = null
                                    )
                                }
                                return TurnDeliveryResult.Replied(outcome.value, targetThreadUrl)
                            }
                            is ProtocolOutcome.NeedsAuth -> {
                                runtimeRegistry.update(account.id) {
                                    it.copy(
                                        status = RuntimeStatus.SESSION_EXPIRED,
                                        activeRoomId = null,
                                        activeRoomName = null,
                                        errorNote = outcome.reason
                                    )
                                }
                                return TurnDeliveryResult.NeedsManual(
                                    reason = "${outcome.reason} — silakan login ulang atau Import Cookie",
                                    threadUrl = targetThreadUrl
                                )
                            }
                            is ProtocolOutcome.FallbackWebView -> {
                                runtimeRegistry.update(account.id) {
                                    it.copy(liveSnippet = "Fallback WebView: ${outcome.reason.take(60)}")
                                }
                                // Fall through seamlessly to WarmWebViewPool below!
                            }
                        }
                    }
                }
                warmPool.executeGroupTurn(
                    account = account,
                    roomId = roomId,
                    roomName = roomName,
                    prompt = prompt,
                    targetThreadUrl = targetThreadUrl,
                    onStreamingChunk = onStreamingChunk,
                    onThreadUrlCaptured = onThreadUrlCaptured
                )
            }

            ProviderType.CUSTOM_SITE -> {
                warmPool.executeGroupTurn(
                    account = account,
                    roomId = roomId,
                    roomName = roomName,
                    prompt = prompt,
                    targetThreadUrl = targetThreadUrl,
                    onStreamingChunk = onStreamingChunk,
                    onThreadUrlCaptured = onThreadUrlCaptured
                )
            }
        }
    }

    /** Execute a Lightweight Direct Chat (⚡) message with optional conversation history. */
    suspend fun executeDirectChat(
        account: AccountEntity,
        prompt: String,
        recentHistory: List<OpenAiApiClient.ChatMessage>,
        onStreamingChunk: (String) -> Unit,
        onStatus: (String) -> Unit = {}
    ): TurnDeliveryResult {
        val poolsById = proxyPoolRepository.getPoolsMapOnce()
        val resolvedProxy = ProxyPoolResolver.resolveForAccount(account, poolsById)

        return when (account.parsedProvider()) {
            ProviderType.OPENAI_API -> executeOpenAiTurn(
                account = account,
                roomId = null,
                roomName = null,
                systemPrompt = account.defaultRole,
                history = recentHistory,
                proxy = resolvedProxy,
                onStreamingChunk = onStreamingChunk
            )

            ProviderType.MUSE -> {
                if (settingsStore.protocolAccelEnabled.value) {
                    val cookieHeader = CookieStoreBridge.exportCookieHeader(account)
                    if (cookieHeader.isNotBlank()) {
                        runtimeRegistry.update(account.id) {
                            it.copy(status = RuntimeStatus.THINKING, liveSnippet = "Menghubungi Muse Native...", errorNote = null)
                        }
                        val outcome = museProtocolClient.sendAndStreamReply(
                            cookieHeader = cookieHeader,
                            proxy = resolvedProxy,
                            prompt = prompt,
                            autoApproveEnabled = settingsStore.autoApproveSafeEnabled.value,
                            onChunk = { partial ->
                                runtimeRegistry.update(account.id) {
                                    it.copy(status = RuntimeStatus.STREAMING, liveSnippet = partial.takeLast(140))
                                }
                                onStreamingChunk(partial)
                            },
                            onStatus = { st ->
                                runtimeRegistry.update(account.id) { it.copy(liveSnippet = st) }
                                onStatus(st)
                            }
                        )
                        when (outcome) {
                            is ProtocolOutcome.Ok -> {
                                runtimeRegistry.update(account.id) {
                                    it.copy(status = RuntimeStatus.ONLINE_IDLE, liveSnippet = outcome.value.take(120), errorNote = null)
                                }
                                return TurnDeliveryResult.Replied(outcome.value, account.lastUrl)
                            }
                            is ProtocolOutcome.NeedsAuth -> {
                                runtimeRegistry.update(account.id) {
                                    it.copy(status = RuntimeStatus.SESSION_EXPIRED, errorNote = outcome.reason)
                                }
                                return TurnDeliveryResult.NeedsManual(
                                    reason = "${outcome.reason} — ketuk tombol WebView atau Import Cookie",
                                    threadUrl = account.lastUrl
                                )
                            }
                            is ProtocolOutcome.FallbackWebView -> {
                                onStatus("Fallback ke Warm WebView (${outcome.reason.take(50)})...")
                            }
                        }
                    } else {
                        onStatus("Cookie belum tersedia, mencoba lewat Warm WebView...")
                    }
                }
                warmPool.executeGroupTurn(
                    account = account,
                    roomId = "direct-${account.id}",
                    roomName = account.displayName,
                    prompt = prompt,
                    targetThreadUrl = account.lastUrl,
                    onStreamingChunk = onStreamingChunk,
                    onThreadUrlCaptured = {}
                )
            }

            ProviderType.CUSTOM_SITE -> {
                warmPool.executeGroupTurn(
                    account = account,
                    roomId = "direct-${account.id}",
                    roomName = account.displayName,
                    prompt = prompt,
                    targetThreadUrl = account.lastUrl ?: account.siteUrl,
                    onStreamingChunk = onStreamingChunk,
                    onThreadUrlCaptured = {}
                )
            }
        }
    }

    private suspend fun executeOpenAiTurn(
        account: AccountEntity,
        roomId: String?,
        roomName: String?,
        systemPrompt: String?,
        history: List<OpenAiApiClient.ChatMessage>,
        proxy: com.zephyrgraphic.musenexus.proxy.ResolvedProxy?,
        onStreamingChunk: (String) -> Unit
    ): TurnDeliveryResult {
        val baseUrl = account.apiBaseUrl.orEmpty()
        val model = account.apiModel.orEmpty()
        runtimeRegistry.update(account.id) {
            it.copy(
                status = if (roomId != null) RuntimeStatus.IN_GROUP_TURN else RuntimeStatus.THINKING,
                activeRoomId = roomId,
                activeRoomName = roomName,
                liveSnippet = "API ($model)...",
                errorNote = null
            )
        }
        val res = openAiApiClient.streamChatCompletion(
            baseUrl = baseUrl,
            apiKey = account.apiKey,
            model = model,
            systemPrompt = systemPrompt,
            history = history,
            proxy = proxy,
            onChunk = { partial ->
                runtimeRegistry.update(account.id) {
                    it.copy(status = RuntimeStatus.STREAMING, liveSnippet = partial.takeLast(140))
                }
                onStreamingChunk(partial)
            }
        )
        return res.fold(
            onSuccess = { reply ->
                runtimeRegistry.update(account.id) {
                    it.copy(
                        status = RuntimeStatus.ONLINE_IDLE,
                        activeRoomId = null,
                        activeRoomName = null,
                        liveSnippet = reply.take(120),
                        errorNote = null
                    )
                }
                TurnDeliveryResult.Replied(reply, null)
            },
            onFailure = { err ->
                val msg = err.message ?: "API error"
                val isRateLimit = msg.contains("429") || msg.contains("rate limit", ignoreCase = true) || msg.contains("rate_limit", ignoreCase = true) || msg.contains("quota", ignoreCase = true)
                runtimeRegistry.update(account.id) {
                    it.copy(
                        status = if (isRateLimit) RuntimeStatus.RATE_LIMITED else RuntimeStatus.ERROR,
                        activeRoomId = null,
                        activeRoomName = null,
                        errorNote = msg
                    )
                }
                if (isRateLimit) TurnDeliveryResult.RateLimited(msg, null) else TurnDeliveryResult.Failed(msg)
            }
        )
    }
}
