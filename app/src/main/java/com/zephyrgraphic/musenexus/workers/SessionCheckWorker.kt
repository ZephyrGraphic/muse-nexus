package com.zephyrgraphic.musenexus.workers

import android.content.Context
import androidx.room.Room
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zephyrgraphic.musenexus.data.local.AppDatabase
import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig
import com.zephyrgraphic.musenexus.data.webview.ProfileManager
import com.zephyrgraphic.musenexus.di.AppModule
import java.util.concurrent.TimeUnit

/**
 * AF-07 headless background sync: periodically re-checks each account's
 * login status against its WebView profile cookie store (no WebView is
 * created). When an account that was logged in is found logged out, its
 * status is updated and a per-agent notification fires (F-12).
 *
 * Honest limits: cookie-store access from a background process depends on
 * the device's WebView provider; when a profile cannot be read, that
 * account is skipped silently instead of being marked logged out.
 */
class SessionCheckWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val db = Room.databaseBuilder(
            applicationContext, AppDatabase::class.java, "muse_nexus.db"
        ).addMigrations(*AppModule.ALL_MIGRATIONS).build()
        try {
            val prefs = applicationContext.getSharedPreferences("muse_nexus_calibration", Context.MODE_PRIVATE)
            val calibration = CalibrationConfig.fromJson(prefs.getString("calibration_config_json", null))
            val dao = db.accountDao()
            for (account in dao.getAllAccountsOnce()) {
                if (account.parsedProvider() == com.zephyrgraphic.musenexus.data.local.ProviderType.OPENAI_API) {
                    continue
                }
                val checkUrl = account.effectiveStartUrl(calibration.baseUrl)
                val nowLoggedIn = try {
                    ProfileManager.isLoggedIn(
                        profileId = account.profileId,
                        baseUrl = checkUrl,
                        customMarkers = calibration.sessionCookieMarkers
                    )
                } catch (_: Exception) {
                    null // profile store unreadable in background: skip, don't guess
                } ?: continue
                if (nowLoggedIn != account.isLoggedIn) {
                    dao.updateLoginStatus(account.id, nowLoggedIn)
                    if (account.isLoggedIn && !nowLoggedIn) {
                        NotificationHelper.notifySessionExpired(applicationContext, account)
                    }
                }
            }
        } catch (_: Exception) {
            return Result.retry()
        } finally {
            db.close()
        }
        return Result.success()
    }
}

/** Schedules/cancels the periodic session check (every 6 hours). */
object SessionCheckScheduler {

    private const val WORK_NAME = "session_check_periodic"

    fun setEnabled(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<SessionCheckWorker>(6, TimeUnit.HOURS)
                .build()
            manager.enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
        } else {
            manager.cancelUniqueWork(WORK_NAME)
        }
    }
}
