package com.zephyrgraphic.musenexus.engine

import android.content.Context
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.webview.CalibrationStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 1-tap & periodic Health Sweeper (v2.0):
 * Checks cookie-store session health for every account (using live-calibrated
 * markers) and probes every currently warm WebView for latency & liveness.
 */
@Singleton
class AccountHealthSweeper @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val accountRepository: AccountRepository,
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
            val cfg = calibrationStore.current
            var online = 0
            var expired = 0
            var warmProbed = 0
            val now = System.currentTimeMillis()

            for (account in accounts) {
                val isWarm = warmPool.isWarm(account.id)
                val (latency, loggedIn) = if (isWarm) {
                    warmProbed++
                    warmPool.probeWarmAccount(account)
                } else {
                    val start = System.currentTimeMillis()
                    val status = accountRepository.checkLoginStatus(
                        account = account,
                        cookieMarkers = cfg.sessionCookieMarkers,
                        baseUrl = cfg.baseUrl
                    )
                    (System.currentTimeMillis() - start) to status
                }

                if (loggedIn != account.isLoggedIn) {
                    accountRepository.updateLoginStatus(account.id, loggedIn)
                }
                if (account.isLoggedIn && !loggedIn) {
                    expired++
                    NotificationHelper.notifySessionExpired(appContext, account)
                }
                if (loggedIn) online++

                val errorMsg = if (!loggedIn && account.isLoggedIn) "Sesi berakhir" else null
                accountRepository.updateHealthCheck(account.id, now, errorMsg)

                runtimeRegistry.update(account.id) { current ->
                    val nextStatus = when {
                        current.status == RuntimeStatus.STREAMING ||
                            current.status == RuntimeStatus.THINKING ||
                            current.status == RuntimeStatus.IN_GROUP_TURN -> current.status
                        !loggedIn && account.isLoggedIn -> RuntimeStatus.SESSION_EXPIRED
                        !loggedIn -> RuntimeStatus.OFFLINE
                        else -> RuntimeStatus.ONLINE_IDLE
                    }
                    current.copy(
                        status = nextStatus,
                        isWarm = isWarm,
                        lastPingMs = latency,
                        errorNote = errorMsg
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
