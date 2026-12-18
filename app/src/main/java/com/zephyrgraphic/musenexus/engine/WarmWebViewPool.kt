package com.zephyrgraphic.musenexus.engine

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
import com.zephyrgraphic.musenexus.data.webview.CalibrationStore
import com.zephyrgraphic.musenexus.data.webview.EmailDetector
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import com.zephyrgraphic.musenexus.data.webview.ProxyApplier
import com.zephyrgraphic.musenexus.data.webview.QuotaDetector
import com.zephyrgraphic.musenexus.protocol.SiteAdapterPresets
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Optional UI callbacks wired only while a warm WebView is attached to a visible Activity screen. */
interface WebViewUiCallbacks {
    fun onProgressChanged(progress: Float) {}
    fun onLoadError(message: String?) {}
    fun onPageFinished(url: String?) {}
    fun onUrlChanged(url: String?) {}
    fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean, url: String?) {}
    fun onEmailDetected(email: String) {}
    fun onQuotaDetected(quota: String) {}
    fun onPermissionRequest(request: PermissionRequest) { request.deny() }
    fun onShowFileChooser(callback: ValueCallback<Array<Uri>>): Boolean {
        callback.onReceiveValue(null)
        return true
    }
    fun onGeolocationPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        callback.invoke(origin, false, false)
    }
}

sealed interface TurnDeliveryResult {
    data class Replied(val text: String, val threadUrl: String?) : TurnDeliveryResult
    data class NeedsManual(val reason: String, val partialText: String? = null, val threadUrl: String?) : TurnDeliveryResult
    data class RateLimited(val detail: String, val threadUrl: String?) : TurnDeliveryResult
    data class Failed(val reason: String) : TurnDeliveryResult
}

/**
 * Hybrid Warm-WebView Pool (v2.0):
 * Keeps 2–4 active MULTI_PROFILE WebViews warm in memory (LRU bounded) so
 * switching accounts is instant, live dashboard status is real-time, and
 * A2A group chat + Live WebView Peek share the exact same live WebView
 * instances without destroying/reloading pages on every turn.
 */
@Singleton
class WarmWebViewPool @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val calibrationStore: CalibrationStore,
    private val settingsStore: SettingsStore,
    private val proxyPoolRepository: ProxyPoolRepository,
    private val runtimeRegistry: AccountRuntimeRegistry
) {
    private class PoolSlot(
        val accountId: String,
        val profileId: String,
        var displayName: String,
        var homeBaseUrl: String,
        val contextWrapper: MutableContextWrapper,
        val webView: WebView,
        var lastTouchedAt: Long = System.currentTimeMillis(),
        var isLoaded: Boolean = false,
        var isDesktopMode: Boolean = false,
        var defaultMobileUa: String = "",
        var currentUrl: String? = null,
        var pendingPageReady: CompletableDeferred<Boolean>? = null,
        var uiCallbacks: WebViewUiCallbacks? = null,
        var activeTurnHandler: ((text: String, isStreaming: Boolean, hasRateLimit: Boolean, count: Int) -> Unit)? = null,
        var activeStreamPulseHandler: (() -> Unit)? = null,
        var activeRateLimitHandler: ((String) -> Unit)? = null,
        var onThreadUrlCaptured: ((String) -> Unit)? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val slots = LinkedHashMap<String, PoolSlot>()
    private val lastBridgeText = ConcurrentHashMap<String, String>()

    private val _warmAccountIds = MutableStateFlow<Set<String>>(emptySet())
    val warmAccountIds: StateFlow<Set<String>> = _warmAccountIds.asStateFlow()

    val maxSlots: Int get() = settingsStore.warmPoolMaxSize.value.coerceIn(2, 4)

    fun isWarm(accountId: String): Boolean = accountId in _warmAccountIds.value

    private inner class MuseJsBridgeImpl {
        @JavascriptInterface
        fun onDomReply(accountId: String, text: String?, isStreaming: Boolean, hasRateLimit: Boolean, count: Int) {
            val clean = text.orEmpty().trim()
            if (clean.isNotEmpty()) lastBridgeText[accountId] = clean
            scope.launch {
                val slot = slots[accountId] ?: return@launch
                if (hasRateLimit) {
                    runtimeRegistry.update(accountId) {
                        it.copy(status = RuntimeStatus.RATE_LIMITED, errorNote = "Rate limit / kuota terdeteksi di halaman")
                    }
                    slot.activeRateLimitHandler?.invoke("Rate limit terdeteksi di halaman Muse.ai")
                } else if (isStreaming) {
                    runtimeRegistry.update(accountId) {
                        it.copy(
                            status = RuntimeStatus.STREAMING,
                            isWarm = true,
                            liveSnippet = clean.takeLast(140).ifBlank { it.liveSnippet },
                            errorNote = null
                        )
                    }
                }
                slot.activeTurnHandler?.invoke(clean, isStreaming, hasRateLimit, count)
            }
        }

        @JavascriptInterface
        fun onStreamSignal(accountId: String, kind: String?, url: String?, statusCode: Int) {
            scope.launch {
                val slot = slots[accountId] ?: return@launch
                slot.activeStreamPulseHandler?.invoke()
                if (kind == "SSE_MSG" || kind == "SSE_FETCH") {
                    runtimeRegistry.update(accountId) {
                        if (it.status == RuntimeStatus.THINKING || it.status == RuntimeStatus.IN_GROUP_TURN) {
                            it.copy(status = RuntimeStatus.STREAMING, isWarm = true)
                        } else it
                    }
                }
            }
        }

        @JavascriptInterface
        fun onRateLimit(accountId: String, detail: String?) {
            scope.launch {
                val msg = detail ?: "HTTP 429 Rate Limit"
                runtimeRegistry.update(accountId) {
                    it.copy(status = RuntimeStatus.RATE_LIMITED, errorNote = msg)
                }
                slots[accountId]?.activeRateLimitHandler?.invoke(msg)
            }
        }

        @JavascriptInterface
        fun onUrlChanged(accountId: String, url: String?) {
            if (url.isNullOrBlank()) return
            scope.launch {
                val slot = slots[accountId] ?: return@launch
                slot.currentUrl = url
                val cfg = calibrationStore.current
                val loggedIn = ProfileManager.isLoggedIn(slot.profileId, cfg.baseUrl, cfg.sessionCookieMarkers)
                runtimeRegistry.update(accountId) {
                    val nextStatus = when {
                        it.status == RuntimeStatus.IN_GROUP_TURN || it.status == RuntimeStatus.STREAMING -> it.status
                        loggedIn -> RuntimeStatus.ONLINE_IDLE
                        else -> it.status
                    }
                    it.copy(currentUrl = url, status = nextStatus)
                }
                slot.uiCallbacks?.onUrlChanged(url)
                slot.uiCallbacks?.onNavigationStateChanged(
                    slot.webView.canGoBack(),
                    slot.webView.canGoForward(),
                    url
                )
                slot.onThreadUrlCaptured?.invoke(url)
            }
        }
    }

    /** Ensure [account] has a live warm WebView in the LRU pool. */
    suspend fun wake(account: AccountEntity, targetUrl: String? = null): Unit =
        withContext(Dispatchers.Main.immediate) {
            val slot = getOrCreateSlot(account, targetUrl)
            slot.lastTouchedAt = System.currentTimeMillis()
            if (!targetUrl.isNullOrBlank() && shouldNavigate(slot.currentUrl, targetUrl)) {
                navigateSlot(slot, targetUrl)
            }
        }

    /** Attach [account]'s warm WebView to a visible Compose FrameLayout container (zero reload). */
    suspend fun attachToContainer(
        account: AccountEntity,
        container: FrameLayout,
        activityContext: Context,
        callbacks: WebViewUiCallbacks,
        targetUrl: String? = null
    ) = withContext(Dispatchers.Main.immediate) {
        val poolsById = withContext(Dispatchers.IO) { proxyPoolRepository.getPoolsMapOnce() }
        ProxyApplier.applyResolved(appContext, ProxyPoolResolver.resolveForAccount(account, poolsById))
        val effectiveUrl = targetUrl ?: account.effectiveStartUrl(calibrationStore.current.baseUrl)
        val slot = getOrCreateSlot(account, effectiveUrl)
        slot.displayName = account.displayName
        slot.homeBaseUrl = account.siteUrl?.takeIf { it.isNotBlank() } ?: calibrationStore.current.baseUrl
        slot.uiCallbacks = callbacks
        slot.lastTouchedAt = System.currentTimeMillis()
        slot.contextWrapper.baseContext = activityContext

        val webView = slot.webView
        (webView.parent as? ViewGroup)?.removeView(webView)
        container.removeAllViews()
        container.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        webView.onResume()

        if (!targetUrl.isNullOrBlank() && shouldNavigate(slot.currentUrl, targetUrl)) {
            navigateSlot(slot, targetUrl)
        } else {
            callbacks.onNavigationStateChanged(
                webView.canGoBack(),
                webView.canGoForward(),
                slot.currentUrl ?: webView.url
            )
        }
    }

    /** Wake up to [maxSlots] accounts cleanly into the Warm Pool. */
    suspend fun wakeBatch(accounts: List<AccountEntity>) {
        val targets = accounts.take(maxSlots)
        for (acc in targets) {
            wake(acc, acc.lastUrl)
        }
    }

    fun canGoBack(accountId: String): Boolean = slots[accountId]?.webView?.canGoBack() == true

    fun goBack(accountId: String): Boolean {
        val slot = slots[accountId] ?: return false
        if (slot.webView.canGoBack()) {
            slot.webView.goBack()
            return true
        }
        return false
    }

    fun goForward(accountId: String): Boolean {
        val slot = slots[accountId] ?: return false
        if (slot.webView.canGoForward()) {
            slot.webView.goForward()
            return true
        }
        return false
    }

    fun loadNewChat(accountId: String) {
        scope.launch {
            val slot = slots[accountId] ?: return@launch
            navigateSlot(slot, slot.homeBaseUrl.ifBlank { calibrationStore.current.baseUrl })
        }
    }

    fun isDesktopMode(accountId: String): Boolean = slots[accountId]?.isDesktopMode == true

    fun setDesktopMode(accountId: String, enabled: Boolean) {
        scope.launch {
            val slot = slots[accountId] ?: return@launch
            slot.isDesktopMode = enabled
            slot.webView.settings.apply {
                userAgentString = if (enabled) DESKTOP_CHROME_UA else slot.defaultMobileUa
                useWideViewPort = enabled
                loadWithOverviewMode = enabled
            }
            slot.webView.reload()
        }
    }

    /** Detach from UI container without destroying the warm WebView (keeps session & DOM alive). */
    fun detachFromContainer(accountId: String, expectedContainer: FrameLayout? = null) {
        scope.launch {
            val slot = slots[accountId] ?: return@launch
            val parent = slot.webView.parent as? ViewGroup
            // Detach basi (antre di scope) tidak boleh membunuh callback/context
            // attach yang lebih baru di container lain.
            if (expectedContainer != null && parent != null && parent != expectedContainer) {
                return@launch
            }
            slot.uiCallbacks = null
            if (parent != null && (expectedContainer == null || parent == expectedContainer)) {
                parent.removeView(slot.webView)
            }
            slot.contextWrapper.baseContext = appContext
        }
    }

    /** Reload an already warm WebView in-place (used by Direct WebView & Live Peek Retry). */
    fun reload(accountId: String) {
        scope.launch {
            slots[accountId]?.webView?.reload()
        }
    }

    /** Hibernate a single account (free RAM while preserving profile cookies on disk). */
    suspend fun hibernate(accountId: String) = withContext(Dispatchers.Main.immediate) {
        val slot = slots.remove(accountId) ?: return@withContext
        destroySlot(slot)
        publishWarmIds()
        runtimeRegistry.update(accountId) {
            it.copy(
                isWarm = false,
                liveSnippet = null,
                status = if (it.status == RuntimeStatus.OFFLINE || it.status == RuntimeStatus.SESSION_EXPIRED) {
                    it.status
                } else {
                    RuntimeStatus.ONLINE_IDLE
                }
            )
        }
    }

    /** Hibernate all warm WebViews (e.g., when Keep-Alive service is stopped). */
    suspend fun hibernateAll() = withContext(Dispatchers.Main.immediate) {
        val ids = slots.keys.toList()
        for (id in ids) hibernate(id)
    }

    /** Must be called before deleting or logging out an account's WebView profile. */
    suspend fun evictAndDestroy(accountId: String) = hibernate(accountId)

    /** Push updated calibration selectors to all currently warm WebViews without reloading. */
    suspend fun broadcastCalibrationUpdate() = withContext(Dispatchers.Main.immediate) {
        val script = MuseJsScripts.buildConfigUpdateScript(calibrationStore.current)
        slots.values.forEach { slot ->
            slot.webView.evaluateJavascript(script, null)
        }
    }

    /** Probe a warm account for responsiveness, login state, URL, email, and quota. */
    suspend fun probeWarmAccount(account: AccountEntity): Pair<Long, Boolean> =
        withContext(Dispatchers.Main.immediate) {
            val start = System.currentTimeMillis()
            val slot = slots[account.id]
            val baseUrl = account.effectiveStartUrl(calibrationStore.current.baseUrl)
            val cfg = SiteAdapterPresets.resolveCalibrationForUrl(baseUrl, calibrationStore.current)
            val loggedIn = ProfileManager.isLoggedIn(account.profileId, baseUrl, cfg.sessionCookieMarkers)
            if (slot == null) {
                return@withContext (System.currentTimeMillis() - start) to loggedIn
            }
            val raw = evalJs(slot.webView, "document.readyState")
            val latency = System.currentTimeMillis() - start
            val alive = !raw.isNullOrBlank()
            runtimeRegistry.update(account.id) {
                it.copy(
                    isWarm = true,
                    lastPingMs = latency,
                    currentUrl = slot.currentUrl ?: slot.webView.url,
                    status = when {
                        !loggedIn -> RuntimeStatus.SESSION_EXPIRED
                        !alive -> RuntimeStatus.ERROR
                        it.status == RuntimeStatus.STREAMING || it.status == RuntimeStatus.IN_GROUP_TURN -> it.status
                        else -> RuntimeStatus.ONLINE_IDLE
                    }
                )
            }
            latency to loggedIn
        }

    /** Capture live Inspector snapshot (cookie names, candidate selectors, recent fetch/SSE URLs). */
    suspend fun captureInspectorSnapshot(account: AccountEntity): InspectorSnapshot =
        withContext(Dispatchers.Main.immediate) {
            val cfg = calibrationStore.current
            val slot = getOrCreateSlot(account, account.lastUrl ?: cfg.baseUrl)
            if (!slot.isLoaded) {
                withTimeoutOrNull(12_000L) { slot.pendingPageReady?.await() }
            }
            val raw = evalJs(slot.webView, MuseJsScripts.buildInspectorProbeScript())
            val probe = MuseJsScripts.parseInspectorProbe(raw)
            val url = probe?.pageUrl?.ifBlank { null } ?: slot.currentUrl ?: cfg.baseUrl
            val cookieNames = ProfileManager.cookieNamesFor(account.profileId, url)
            val snapshot = InspectorSnapshot(
                accountId = account.id,
                accountName = account.displayName,
                pageUrl = url,
                cookieNames = cookieNames,
                detectedInputs = probe?.inputs.orEmpty(),
                detectedButtons = probe?.buttons.orEmpty(),
                detectedMessages = probe?.messages.orEmpty(),
                recentNetworkUrls = probe?.networkUrls.orEmpty()
            )
            runtimeRegistry.setInspectorSnapshot(snapshot)
            snapshot
        }

    /**
     * Core v2.0 Group Turn Execution:
     * 1. Ensures warm WebView & applies proxy (caller enforces proxy-aware concurrency).
     * 2. Navigates to dedicated [targetThreadUrl] if needed.
     * 3. Captures baseline reply snapshot before injecting [prompt].
     * 4. Streams reply chunks in real time via JS Bridge + safety heartbeat until stabilized.
     * 5. Returns final reply text + captured SPA threadUrl.
     */
    suspend fun executeGroupTurn(
        account: AccountEntity,
        roomId: String,
        roomName: String,
        prompt: String,
        targetThreadUrl: String?,
        onStreamingChunk: (String) -> Unit,
        onThreadUrlCaptured: (String) -> Unit
    ): TurnDeliveryResult = withContext(Dispatchers.Main.immediate) {
        val poolsById = withContext(Dispatchers.IO) { proxyPoolRepository.getPoolsMapOnce() }
        ProxyApplier.applyResolved(appContext, ProxyPoolResolver.resolveForAccount(account, poolsById))

        val desiredUrl = targetThreadUrl?.takeIf { it.isNotBlank() }
            ?: account.effectiveStartUrl(calibrationStore.current.baseUrl)
        val cfg = SiteAdapterPresets.resolveCalibrationForUrl(desiredUrl, calibrationStore.current)
        val slot = getOrCreateSlot(account, desiredUrl)
        slot.lastTouchedAt = System.currentTimeMillis()
        slot.onThreadUrlCaptured = onThreadUrlCaptured

        runtimeRegistry.update(account.id) {
            it.copy(
                status = RuntimeStatus.IN_GROUP_TURN,
                isWarm = true,
                activeRoomId = roomId,
                activeRoomName = roomName,
                liveSnippet = "Menyiapkan giliran…",
                errorNote = null
            )
        }

        if (shouldNavigate(slot.currentUrl, desiredUrl)) {
            navigateSlot(slot, desiredUrl)
        }
        if (!slot.isLoaded) {
            withTimeoutOrNull(18_000L) { slot.pendingPageReady?.await() }
        }
        // Small settle delay for SPA hydration after load
        delay(900L)

        // Ensure latest calibration & JS bridge are active
        evalJs(slot.webView, MuseJsScripts.buildBridgeBootstrapScript(account.id, cfg))

        // Capture baseline BEFORE sending prompt so older messages are never returned as new replies
        val baselineRaw = evalJs(slot.webView, MuseJsScripts.buildExtractStateScript(cfg))
        val baseline = MuseJsScripts.parseExtractState(baselineRaw)
        val baselineText = baseline?.text.orEmpty()
        val baselineCount = baseline?.messageCount ?: 0

        // Inject prompt
        val sendRaw = evalJs(slot.webView, MuseJsScripts.buildSendPromptScript(prompt, cfg))
        when (MuseJsScripts.parseSendStatus(sendRaw)) {
            MuseJsScripts.SendStatus.SENT, MuseJsScripts.SendStatus.SENT_ENTER -> Unit
            MuseJsScripts.SendStatus.FILLED_NO_BUTTON -> {
                runtimeRegistry.update(account.id) {
                    it.copy(status = RuntimeStatus.ONLINE_IDLE, liveSnippet = "Perlu ketuk kirim manual")
                }
                return@withContext TurnDeliveryResult.NeedsManual(
                    reason = "Prompt terisi tapi tombol kirim tidak terdeteksi — buka Live Peek untuk ketuk kirim",
                    threadUrl = slot.currentUrl
                )
            }
            MuseJsScripts.SendStatus.NOT_FOUND -> {
                runtimeRegistry.update(account.id) {
                    it.copy(status = RuntimeStatus.ERROR, errorNote = "Kolom chat tidak ditemukan")
                }
                return@withContext TurnDeliveryResult.NeedsManual(
                    reason = "Kolom input Muse.ai tidak ditemukan — buka Live Peek (cek login/CAPTCHA) atau kalibrasi di Inspector",
                    threadUrl = slot.currentUrl
                )
            }
            else -> {
                return@withContext TurnDeliveryResult.NeedsManual(
                    reason = "Injeksi prompt gagal ($sendRaw) — buka Live Peek untuk kirim manual",
                    threadUrl = slot.currentUrl
                )
            }
        }

        runtimeRegistry.update(account.id) {
            it.copy(status = RuntimeStatus.THINKING, liveSnippet = "Menunggu respons Muse…")
        }

        val normalizedPrompt = prompt.trim()
        var latestReply = ""
        var lastChangeAt = System.currentTimeMillis()
        var lastStreamPulseAt = System.currentTimeMillis()
        var currentlyStreaming = true
        var rateLimitedDetail: String? = null

        slot.activeStreamPulseHandler = { lastStreamPulseAt = System.currentTimeMillis() }
        slot.activeRateLimitHandler = { detail -> rateLimitedDetail = detail }
        slot.activeTurnHandler = { text, isStreaming, hasRateLimit, count ->
            if (hasRateLimit) {
                rateLimitedDetail = "Rate limit / batas kuota terdeteksi"
            }
            val isNewCandidate = text.isNotBlank() &&
                text != baselineText &&
                text != normalizedPrompt &&
                (count > baselineCount || text.length != baselineText.length)
            if (isNewCandidate && text != latestReply) {
                latestReply = text
                lastChangeAt = System.currentTimeMillis()
                onStreamingChunk(text)
            }
            currentlyStreaming = isStreaming
        }

        try {
            val startedAt = System.currentTimeMillis()
            val maxWaitMs = 120_000L
            while (System.currentTimeMillis() - startedAt < maxWaitMs) {
                delay(1_100L)

                rateLimitedDetail?.let { detail ->
                    return@withContext TurnDeliveryResult.RateLimited(detail, slot.currentUrl)
                }

                // Safety heartbeat poll in case SPA updates bypass MutationObserver
                val pollRaw = evalJs(slot.webView, MuseJsScripts.buildExtractStateScript(cfg))
                val polled = MuseJsScripts.parseExtractState(pollRaw)
                if (polled != null) {
                    if (polled.hasRateLimit) {
                        return@withContext TurnDeliveryResult.RateLimited(
                            "Batas kuota / rate limit terdeteksi di Muse.ai",
                            slot.currentUrl
                        )
                    }
                    val isNewCandidate = polled.text.isNotBlank() &&
                        polled.text != baselineText &&
                        polled.text != normalizedPrompt &&
                        (polled.messageCount > baselineCount || polled.text.length != baselineText.length)
                    if (isNewCandidate && polled.text != latestReply) {
                        latestReply = polled.text
                        lastChangeAt = System.currentTimeMillis()
                        runtimeRegistry.update(account.id) {
                            it.copy(status = RuntimeStatus.STREAMING, liveSnippet = latestReply.takeLast(140))
                        }
                        onStreamingChunk(latestReply)
                    }
                    currentlyStreaming = polled.isStreaming
                }

                val now = System.currentTimeMillis()
                val stableForMs = now - lastChangeAt
                val quietNetForMs = now - lastStreamPulseAt
                if (latestReply.isNotBlank() && !currentlyStreaming && stableForMs >= 2_500L && quietNetForMs >= 2_000L) {
                    val capturedUrl = slot.webView.url ?: slot.currentUrl
                    runtimeRegistry.update(account.id) {
                        it.copy(
                            status = RuntimeStatus.ONLINE_IDLE,
                            activeRoomId = null,
                            activeRoomName = null,
                            liveSnippet = latestReply.take(120),
                            currentUrl = capturedUrl
                        )
                    }
                    return@withContext TurnDeliveryResult.Replied(latestReply, capturedUrl)
                }
            }

            // Timeout reached
            val finalUrl = slot.webView.url ?: slot.currentUrl
            if (latestReply.isNotBlank()) {
                runtimeRegistry.update(account.id) {
                    it.copy(status = RuntimeStatus.ONLINE_IDLE, activeRoomId = null, activeRoomName = null)
                }
                return@withContext TurnDeliveryResult.Replied(latestReply, finalUrl)
            }
            runtimeRegistry.update(account.id) {
                it.copy(
                    status = RuntimeStatus.ONLINE_IDLE,
                    activeRoomId = null,
                    activeRoomName = null,
                    errorNote = "Timeout menangkap balasan otomatis"
                )
            }
            return@withContext TurnDeliveryResult.NeedsManual(
                reason = "Timeout menangkap balasan — buka Live Peek untuk menyalin atau selesaikan manual",
                threadUrl = finalUrl
            )
        } finally {
            slot.activeTurnHandler = null
            slot.activeStreamPulseHandler = null
            slot.activeRateLimitHandler = null
            slot.onThreadUrlCaptured = null
        }
    }

    /** Manually extract whatever latest reply is currently visible on [account]'s warm WebView. */
    suspend fun grabCurrentReply(account: AccountEntity): Pair<String?, String?> =
        withContext(Dispatchers.Main.immediate) {
            val slot = slots[account.id] ?: return@withContext null to null
            val raw = evalJs(slot.webView, MuseJsScripts.buildExtractStateScript(calibrationStore.current))
            val parsed = MuseJsScripts.parseExtractState(raw)
            parsed?.text?.ifBlank { null } to (slot.webView.url ?: slot.currentUrl)
        }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateSlot(account: AccountEntity, initialUrl: String?): PoolSlot {
        slots[account.id]?.let { existing ->
            existing.lastTouchedAt = System.currentTimeMillis()
            return existing
        }
        evictIfOverCapacity(protectAccountId = account.id)

        val wrapper = MutableContextWrapper(appContext)
        val webView = WebView(wrapper)
        ProfileManager.attachProfile(webView, account.profileId)
        val sanitizedMobileUa = sanitizeMobileUserAgent(webView.settings.userAgentString)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            setGeolocationEnabled(true)
            mediaPlaybackRequiresUserGesture = false
            userAgentString = sanitizedMobileUa
        }
        webView.addJavascriptInterface(MuseJsBridgeImpl(), "MuseBridge")

        val homeUrl = account.siteUrl?.takeIf { it.isNotBlank() } ?: calibrationStore.current.baseUrl
        val slot = PoolSlot(
            accountId = account.id,
            profileId = account.profileId,
            displayName = account.displayName,
            homeBaseUrl = homeUrl,
            contextWrapper = wrapper,
            webView = webView,
            defaultMobileUa = sanitizedMobileUa,
            pendingPageReady = CompletableDeferred()
        )

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                slot.uiCallbacks?.onProgressChanged(newProgress / 100f)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val cb = slot.uiCallbacks
                if (cb != null) cb.onPermissionRequest(request) else request.deny()
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                val cb = slot.uiCallbacks
                return if (cb != null) cb.onShowFileChooser(filePathCallback) else {
                    filePathCallback.onReceiveValue(null)
                    true
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                val cb = slot.uiCallbacks
                if (cb != null) cb.onGeolocationPrompt(origin, callback)
                else callback.invoke(origin, false, false)
            }
        }

        webView.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mimeType)
                    .setTitle(fileName)
                    .setDescription("Muse Nexus — unduhan dari ${slot.displayName}")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                ProfileManager.cookiesFor(slot.profileId, url)?.let { req.addRequestHeader("Cookie", it) }
                req.addRequestHeader("User-Agent", webView.settings.userAgentString)
                (appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(appContext, "Unduhan dimulai: $fileName", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(appContext, "Unduhan gagal dimulai", Toast.LENGTH_SHORT).show()
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                val scheme = url.substringBefore(":", "")
                if (scheme in listOf("tel", "mailto", "sms", "smsto", "geo")) {
                    runCatching {
                        appContext.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                slot.isLoaded = false
                slot.currentUrl = url
                slot.uiCallbacks?.onLoadError(null)
                runtimeRegistry.update(account.id) {
                    it.copy(
                        isWarm = true,
                        currentUrl = url,
                        status = if (it.status == RuntimeStatus.IN_GROUP_TURN || it.status == RuntimeStatus.STREAMING) {
                            it.status
                        } else {
                            RuntimeStatus.WARM_LOADING
                        }
                    )
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                slot.isLoaded = true
                slot.currentUrl = url
                slot.pendingPageReady?.complete(true)
                val cfg = SiteAdapterPresets.resolveCalibrationForUrl(url ?: slot.homeBaseUrl, calibrationStore.current)
                view?.evaluateJavascript(MuseJsScripts.buildBridgeBootstrapScript(account.id, cfg), null)

                val checkUrl = url?.takeIf { it.startsWith("http") } ?: slot.homeBaseUrl
                val loggedIn = ProfileManager.isLoggedIn(slot.profileId, checkUrl, cfg.sessionCookieMarkers)
                runtimeRegistry.update(account.id) {
                    it.copy(
                        isWarm = true,
                        currentUrl = url,
                        status = when {
                            it.status == RuntimeStatus.IN_GROUP_TURN || it.status == RuntimeStatus.STREAMING -> it.status
                            loggedIn -> RuntimeStatus.ONLINE_IDLE
                            else -> RuntimeStatus.OFFLINE
                        }
                    )
                }
                slot.uiCallbacks?.onUrlChanged(url)
                slot.uiCallbacks?.onNavigationStateChanged(
                    view?.canGoBack() == true,
                    view?.canGoForward() == true,
                    url
                )
                slot.uiCallbacks?.onPageFinished(url)
                slot.onThreadUrlCaptured?.invoke(url.orEmpty())

                view?.evaluateJavascript(EmailDetector.SCRIPT) { raw ->
                    EmailDetector.parseResult(raw)?.let { email ->
                        slot.uiCallbacks?.onEmailDetected(email)
                    }
                }
                view?.evaluateJavascript(QuotaDetector.SCRIPT) { raw ->
                    QuotaDetector.parseResult(raw)?.let { quota ->
                        slot.uiCallbacks?.onQuotaDetected(quota)
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    val msg = error?.description?.toString() ?: "Halaman gagal dimuat"
                    slot.pendingPageReady?.complete(false)
                    slot.uiCallbacks?.onLoadError(msg)
                    runtimeRegistry.update(account.id) {
                        it.copy(status = RuntimeStatus.ERROR, errorNote = msg)
                    }
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                scope.launch { hibernate(account.id) }
                return true
            }
        }

        slots[account.id] = slot
        publishWarmIds()

        val loadTarget = initialUrl?.takeIf { it.isNotBlank() }
            ?: account.effectiveStartUrl(calibrationStore.current.baseUrl)
        slot.currentUrl = loadTarget
        runtimeRegistry.update(account.id) {
            it.copy(isWarm = true, status = RuntimeStatus.WARM_LOADING, currentUrl = loadTarget)
        }
        webView.loadUrl(loadTarget)
        return slot
    }

    private fun navigateSlot(slot: PoolSlot, targetUrl: String) {
        slot.isLoaded = false
        slot.pendingPageReady = CompletableDeferred()
        slot.currentUrl = targetUrl
        slot.webView.loadUrl(targetUrl)
    }

    private fun shouldNavigate(currentUrl: String?, targetUrl: String): Boolean {
        if (currentUrl.isNullOrBlank()) return true
        return currentUrl.trimEnd('/') != targetUrl.trimEnd('/')
    }

    private fun evictIfOverCapacity(protectAccountId: String) {
        val cap = maxSlots
        while (slots.size >= cap) {
            val victim = slots.values
                .filter { it.accountId != protectAccountId && it.uiCallbacks == null && it.activeTurnHandler == null }
                .minByOrNull { it.lastTouchedAt }
                ?: slots.values.filter { it.accountId != protectAccountId }.minByOrNull { it.lastTouchedAt }
                ?: break
            slots.remove(victim.accountId)
            destroySlot(victim)
            runtimeRegistry.update(victim.accountId) {
                it.copy(isWarm = false, liveSnippet = null)
            }
        }
        publishWarmIds()
    }

    private fun destroySlot(slot: PoolSlot) {
        slot.pendingPageReady?.complete(false)
        slot.uiCallbacks = null
        slot.activeTurnHandler = null
        slot.activeStreamPulseHandler = null
        slot.activeRateLimitHandler = null
        slot.onThreadUrlCaptured = null
        (slot.webView.parent as? ViewGroup)?.removeView(slot.webView)
        slot.contextWrapper.baseContext = appContext
        runCatching {
            slot.webView.stopLoading()
            // Lepas client dulu agar callback yang sudah antre (onPageFinished
            // dsb.) tidak menyentuh WebView yang sudah di-destroy.
            slot.webView.webViewClient = WebViewClient()
            slot.webView.webChromeClient = null
            slot.webView.setDownloadListener(null)
            slot.webView.removeJavascriptInterface("MuseBridge")
            slot.webView.destroy()
        }
    }

    private fun publishWarmIds() {
        _warmAccountIds.value = slots.keys.toSet()
    }

    private suspend fun evalJs(webView: WebView, script: String): String? =
        // Timeout wajib: bila WebView di-destroy/hibernate sebelum callback JS
        // kembali, evaluateJavascript tidak pernah memanggil callback dan
        // coroutine akan menggantung selamanya (membatalkan cap turn).
        withTimeoutOrNull(15_000L) {
            suspendCancellableCoroutine { cont ->
                webView.evaluateJavascript(script) { value ->
                    if (cont.isActive) cont.resume(value)
                }
            }
        }

    companion object {
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /**
         * Removes the Android WebView `; wv)` marker so Google OAuth / Passkey
         * login flows inside Muse.ai are not blocked with `403 disallowed_useragent`.
         */
        fun sanitizeMobileUserAgent(rawUa: String): String =
            rawUa.replace("; wv)", ")")
                .replace("Version/4.0 ", "")
                .trim()
    }
}
