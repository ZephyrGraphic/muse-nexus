package com.zephyrgraphic.musenexus.data.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.zephyrgraphic.musenexus.MainActivity

/**
 * Local activity notifications (F-12). Triggers that exist today:
 * a session expiring (detected when a page load finds the account logged
 * out) and a group-chat broadcast finishing. Real-time "new reply"
 * detection would need background polling (AF-07), which is not built —
 * these notifications never claim otherwise.
 */
object NotificationHelper {

    const val CHANNEL_ID = "activity_alerts"
    const val CHANNEL_KEEP_ALIVE = "keep_alive_service"
    const val ID_KEEP_ALIVE = 1001
    private const val ID_BROADCAST = 1002
    private const val ID_GROUP_RUN = 1003

    /** Stable per-agent notification slot: each account's alerts coexist. */
    fun sessionNotificationId(accountId: String): Int =
        2000 + (accountId.hashCode() and 0x3FF)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val alertChannel = NotificationChannel(
                CHANNEL_ID,
                "Aktivitas Akun",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Sesi berakhir dan hasil percakapan group chat" }
            val keepAliveChannel = NotificationChannel(
                CHANNEL_KEEP_ALIVE,
                "Layanan Keep-Alive 24/7",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga Warm Pool akun Muse dan orkestrator grup tetap aktif di background"
                setShowBadge(false)
            }
            manager.createNotificationChannel(alertChannel)
            manager.createNotificationChannel(keepAliveChannel)
        }
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun post(context: Context, id: Int, title: String, text: String) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted (Android 13+): stay silent.
        }
    }

    /** Per-agent session alert: posted in the account's own slot (F-12 refinement). */
    fun notifySessionExpired(context: Context, account: com.zephyrgraphic.musenexus.data.local.AccountEntity) {
        if (!account.notifyEnabled) return
        post(
            context, sessionNotificationId(account.id),
            "Sesi berakhir — ${account.displayName}",
            "Akun \"${account.displayName}\" terdeteksi logout. Buka akunnya untuk login ulang."
        )
    }

    /** Broadcast summary with a per-agent status line for every enabled account. */
    fun notifyBroadcastFinished(context: Context, lines: List<String>, sent: Int, manual: Int, failed: Int) {
        if (lines.isEmpty()) return
        val text = buildString {
            append("Terkirim: $sent • Perlu manual: $manual • Gagal: $failed")
            lines.forEach { append("\n").append(it) }
        }
        post(context, ID_BROADCAST, "Broadcast selesai", text)
    }

    /** Persistent Group Room run summary notification (v2.0). */
    fun notifyGroupRunFinished(context: Context, roomName: String, participants: List<String>) {
        if (participants.isEmpty()) return
        post(
            context,
            ID_GROUP_RUN,
            "Grup selesai — $roomName",
            "Anggota aktif: ${participants.joinToString(", ")}"
        )
    }
}
