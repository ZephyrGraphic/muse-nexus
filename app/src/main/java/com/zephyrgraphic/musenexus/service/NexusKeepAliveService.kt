package com.zephyrgraphic.musenexus.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zephyrgraphic.musenexus.MainActivity
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.repository.AccountRepository
import com.zephyrgraphic.musenexus.data.settings.SettingsStore
import com.zephyrgraphic.musenexus.engine.AccountHealthSweeper
import com.zephyrgraphic.musenexus.engine.AccountRuntimeRegistry
import com.zephyrgraphic.musenexus.engine.GroupOrchestrator
import com.zephyrgraphic.musenexus.engine.OrchestratorRunState
import com.zephyrgraphic.musenexus.engine.WarmWebViewPool
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Always-On Persistent Keep-Alive Foreground Service (v2.0).
 * Keeps the Warm-WebView Pool, live dashboard telemetry, periodic active health
 * sweep, and multi-round A2A group orchestration running reliably in the background.
 */
@AndroidEntryPoint
class NexusKeepAliveService : Service() {

    @Inject lateinit var warmPool: WarmWebViewPool
    @Inject lateinit var runtimeRegistry: AccountRuntimeRegistry
    @Inject lateinit var orchestrator: GroupOrchestrator
    @Inject lateinit var healthSweeper: AccountHealthSweeper
    @Inject lateinit var settingsStore: SettingsStore
    @Inject lateinit var accountRepository: AccountRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopsStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_RESUME -> {
                if (orchestrator.state.value.isPaused) orchestrator.resumeRun()
                else orchestrator.pauseRun()
                return START_STICKY
            }
            ACTION_STOP_GROUP -> {
                orchestrator.stopRun()
                return START_STICKY
            }
            ACTION_STOP_SERVICE -> {
                settingsStore.setKeepAliveEnabled(false)
                orchestrator.stopRun()
                serviceScope.launch {
                    warmPool.hibernateAll()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }

        NotificationHelper.ensureChannel(this)
        val initial = buildNotification(
            warmCount = warmPool.warmAccountIds.value.size,
            maxWarm = warmPool.maxSlots,
            onlineCount = 0,
            totalCount = 0,
            runState = orchestrator.state.value
        )
        startForegroundSafe(initial)
        runtimeRegistry.setKeepAliveRunning(true)

        if (!loopsStarted) {
            loopsStarted = true
            startObservers()
            startPeriodicHealthSweep()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runtimeRegistry.setKeepAliveRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NotificationHelper.ID_KEEP_ALIVE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationHelper.ID_KEEP_ALIVE, notification)
        }
    }

    private fun startObservers() {
        serviceScope.launch {
            combine(
                warmPool.warmAccountIds,
                accountRepository.getAllAccounts(),
                orchestrator.state
            ) { warmIds, accounts, runState ->
                Triple(warmIds.size, accounts.count { it.isLoggedIn } to accounts.size, runState)
            }.collect { (warmCount, counts, runState) ->
                val notification = buildNotification(
                    warmCount = warmCount,
                    maxWarm = warmPool.maxSlots,
                    onlineCount = counts.first,
                    totalCount = counts.second,
                    runState = runState
                )
                try {
                    NotificationManagerCompat.from(this@NexusKeepAliveService)
                        .notify(NotificationHelper.ID_KEEP_ALIVE, notification)
                } catch (_: SecurityException) {
                    // POST_NOTIFICATIONS not granted; service still runs.
                }
                delay(1_200L)
            }
        }
    }

    private fun startPeriodicHealthSweep() {
        serviceScope.launch(Dispatchers.IO) {
            delay(3_000L)
            while (true) {
                runCatching { healthSweeper.sweepAll() }
                val intervalMs = settingsStore.healthSweepIntervalMin.value.coerceIn(5, 120) * 60_000L
                delay(intervalMs)
            }
        }
    }

    private fun buildNotification(
        warmCount: Int,
        maxWarm: Int,
        onlineCount: Int,
        totalCount: Int,
        runState: OrchestratorRunState
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (runState.isRunning && !runState.activeRoomName.isNullOrBlank()) {
            "Muse Nexus • ${runState.activeRoomName}"
        } else {
            "Muse Nexus Aktif (24/7)"
        }

        val text = if (runState.isRunning) {
            runState.statusBanner ?: "Ronde ${runState.currentTurn}/${runState.maxTurns}"
        } else {
            "$warmCount/$maxWarm Warm RAM • $onlineCount/$totalCount akun online"
        }

        val builder = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_KEEP_ALIVE)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        if (runState.isRunning) {
            val pauseLabel = if (runState.isPaused) "Lanjut" else "Jeda"
            builder.addAction(
                0,
                pauseLabel,
                serviceActionIntent(ACTION_PAUSE_RESUME, 11)
            )
            builder.addAction(
                0,
                "Stop Grup",
                serviceActionIntent(ACTION_STOP_GROUP, 12)
            )
        }
        builder.addAction(
            0,
            "Matikan",
            serviceActionIntent(ACTION_STOP_SERVICE, 13)
        )
        return builder.build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, NexusKeepAliveService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_START = "com.zephyrgraphic.musenexus.action.KEEP_ALIVE_START"
        const val ACTION_PAUSE_RESUME = "com.zephyrgraphic.musenexus.action.PAUSE_RESUME"
        const val ACTION_STOP_GROUP = "com.zephyrgraphic.musenexus.action.STOP_GROUP"
        const val ACTION_STOP_SERVICE = "com.zephyrgraphic.musenexus.action.STOP_SERVICE"

        fun syncState(context: Context, enabled: Boolean) {
            val appCtx = context.applicationContext
            if (enabled) {
                val intent = Intent(appCtx, NexusKeepAliveService::class.java).setAction(ACTION_START)
                runCatching { ContextCompat.startForegroundService(appCtx, intent) }
            } else {
                val intent = Intent(appCtx, NexusKeepAliveService::class.java)
                runCatching { appCtx.stopService(intent) }
            }
        }
    }
}
