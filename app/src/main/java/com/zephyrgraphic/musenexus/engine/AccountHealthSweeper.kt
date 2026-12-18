package com.zephyrgraphic.musenexus.engine

import android.content.Context
import com.zephyrgraphic.musenexus.data.local.ProviderType
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.data.webview.CalibrationStore
import com.zephyrgraphic.musenexus.protocol.CookieStoreBridge
import com.zephyrgraphic.musenexus.protocol.MuseProtocolClient
import com.zephyrgraphic.musenexus.protocol.OpenAiApiClient
import com.zephyrgraphic.musenexus.protocol.ProtocolOutcome
import com.zephyrgraphic.musenexus.proxy.ProxyPoolResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 1-tap & periodic Multi-Provider Health Sweeper (v3.0):
 * - MUSE: runs native `auth/check` + RSC Quota % + Reset Countdown sync (fallback to Warm WebView/cookie).
 * - OPENAI_API: probes `/models` through account's resolved proxy to verify API key & model readiness.
 * - CUSTOM_SITE: checks isolated profile cookie health & warm WebView liveness.
 */
@Singleton
class AccountHealthSweeper @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val accountRepository: AccountRepository,
    private val proxyPoolRepository: ProxyPoolRepository,
    private val museProtocolClient: MuseProtocolClient,
    private val openAiApiClient: OpenAiApiClient,
    private val calibrationStore: CalibrationStore,
    private val runtimeRegistry: AccountRuntimeRegistry,
    private val warmPool: WarmWebViewPool
) {
    data class SweepSummary(
        val total: Int,
        val online: Int,
        val expired: Int,
        val warmProbed: Int
    )

    suspend fun sweepAll(): SweepSummary {
        if (runtimeRegistry.isSweeping.value) {
            val all = accountRepository.getAllAccountsOnce()
            return SweepSummary(all.size, all.count { it.isLoggedIn }, 0, warmPool.warmAccountIds.value.size)
        }
        runtimeRegistry.setSweeping(true)
        try {
            val accounts = accountRepository.getAllAccountsOnce()
            val poolsById = proxyPoolRepository.getPoolsMapOnce()
            val cfg = calibrationStore.current
            var online = 0
            var expired = 0
            var warmProbed = 0
            val now = System.currentTimeMillis()

            for (account in accounts) {
                val resolvedProxy = ProxyPoolResolver.resolveForAccount(account, poolsById)
                val isWarm = warmPool.isWarm(account.id)
                var latency = 0L
                var loggedIn = false
                var errorMsg: String? = null

                when (account.parsedProvider()) {
                    ProviderType.OPENAI_API -> {
                        val start = System.currentTimeMillis()
                        val res = openAiApiClient.fetchModels(
                            baseUrl = account.apiBaseUrl.orEmpty(),
                            apiKey = account.apiKey,
                            proxy = resolvedProxy
                        )
                        latency = System.currentTimeMillis() - start
                        res.fold(
                            onSuccess = { models ->
                                loggedIn = true
                                val modelLabel = account.apiModel?.takeIf { it.isNotBlank() }
                                    ?: models.firstOrNull()
                                    ?: "API Siap"
                                accountRepository.updateRichQuota(
                                    id = account.id,
                                    quotaInfo = "$modelLabel (${models.size} model)",
                                    quotaPercent = 100,
                                    resetText = "API Aktif",
                                    extraQuota = null,
                                    syncedAt = now
                                )
                            },
                            onFailure = { err ->
                                loggedIn = false
                                errorMsg = err.message ?: "API tidak dapat dijangkau"
                            }
                        )
                    }

                    ProviderType.MUSE -> {
                        val start = System.currentTimeMillis()
                        val cookieHeader = CookieStoreBridge.exportCookieHeader(account)
                        if (cookieHeader.isNotBlank()) {
                            when (val st = museProtocolClient.fetchAccountStatus(cookieHeader, resolvedProxy)) {
                                is ProtocolOutcome.Ok -> {
                                    latency = System.currentTimeMillis() - start
                                    loggedIn = true
                                    val v = st.value
                                    if (v.quotaText != null || v.remainingPercent != null || v.resetText != null) {
                                        accountRepository.updateRichQuota(
                                            id = account.id,
                                            quotaInfo = v.quotaText ?: account.quotaInfo,
                                            quotaPercent = v.remainingPercent ?: account.quotaPercent,
                                            resetText = v.resetText ?: account.quotaResetText,
                                            extraQuota = v.extraQuotaText ?: account.extraQuotaInfo,
                                            syncedAt = now
                                        )
                                    }
                                }
                                is ProtocolOutcome.NeedsAuth -> {
                                    latency = System.currentTimeMillis() - start
                                    loggedIn = false
                                    errorMsg = st.reason
                                }
                                is ProtocolOutcome.FallbackWebView -> {
                                    if (isWarm) {
                                        warmProbed++
                                        val (lat, ok) = warmPool.probeWarmAccount(account)
                                        latency = lat
                                        loggedIn = ok
                                    } else {
                                        latency = System.currentTimeMillis() - start
                                        loggedIn = accountRepository.checkLoginStatus(
                                            account = account,
                                            cookieMarkers = cfg.sessionCookieMarkers,
                                            baseUrl = cfg.baseUrl
                                        )
                                    }
                                }
                            }
                        } else if (isWarm) {
                            warmProbed++
                            val (lat, ok) = warmPool.probeWarmAccount(account)
                            latency = lat
                            loggedIn = ok
                        } else {
                            latency = System.currentTimeMillis() - start
                            loggedIn = false
                        }
                    }

                    ProviderType.CUSTOM_SITE -> {
                        if (isWarm) {
                            warmProbed++
                            val (lat, ok) = warmPool.probeWarmAccount(account)
                            latency = lat
                            loggedIn = ok
                        } else {
                            val start = System.currentTimeMillis()
                            val cookieHeader = CookieStoreBridge.exportCookieHeader(account)
                            latency = System.currentTimeMillis() - start
                            loggedIn = cookieHeader.isNotBlank()
                        }
                    }
                }

                if (loggedIn != account.isLoggedIn) {
                    accountRepository.updateLoginStatus(account.id, loggedIn)
                }
                if (account.isLoggedIn && !loggedIn) {
                    expired++
                    NotificationHelper.notifySessionExpired(appContext, account)
                }
                if (loggedIn) online++

                val finalError = errorMsg ?: if (!loggedIn && account.isLoggedIn) "Sesi berakhir" else null
                accountRepository.updateHealthCheck(account.id, now, finalError)

                runtimeRegistry.update(account.id) { current ->
                    val nextStatus = when {
                        current.status == RuntimeStatus.STREAMING ||
                            current.status == RuntimeStatus.THINKING ||
                            current.status == RuntimeStatus.IN_GROUP_TURN -> current.status
                        !loggedIn && account.isLoggedIn -> RuntimeStatus.SESSION_EXPIRED
                        !loggedIn && finalError != null -> RuntimeStatus.ERROR
                        !loggedIn -> RuntimeStatus.OFFLINE
                        else -> RuntimeStatus.ONLINE_IDLE
                    }
                    current.copy(
                        status = nextStatus,
                        isWarm = isWarm,
                        lastPingMs = latency,
                        errorNote = finalError
                    )
                }
            }
            return SweepSummary(
                total = accounts.size,
                online = online,
                expired = expired,
                warmProbed = warmProbed
            )
        } finally {
            runtimeRegistry.setSweeping(false)
        }
    }
}
