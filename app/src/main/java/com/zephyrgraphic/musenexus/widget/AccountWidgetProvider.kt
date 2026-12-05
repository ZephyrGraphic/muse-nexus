package com.zephyrgraphic.musenexus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.room.Room
import com.zephyrgraphic.musenexus.MainActivity
import com.zephyrgraphic.musenexus.R
import com.zephyrgraphic.musenexus.data.local.AppDatabase
import com.zephyrgraphic.musenexus.di.AppModule
import kotlinx.coroutines.runBlocking

/**
 * Home-screen widget (F-13): account summary + quick switching.
 * Shows up to 3 most-recent accounts; tapping one opens the app directly
 * on that account's WebView (MainActivity reads EXTRA_OPEN_ACCOUNT).
 * Data is read straight from the Room database (same name + migrations
 * as the Hilt-provided instance).
 */
class AccountWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val db = Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, "muse_nexus.db"
                ).addMigrations(*AppModule.ALL_MIGRATIONS).build()
                val accounts = runBlocking { db.accountDao().getAllAccountsOnce() }
                db.close()
                for (id in ids) {
                    manager.updateAppWidget(id, buildViews(context, accounts.map { it.displayName to it.isLoggedIn to it.id }))
                }
            } catch (_: Exception) {
                for (id in ids) {
                    manager.updateAppWidget(id, buildViews(context, emptyList()))
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun openIntent(context: Context, accountId: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (accountId != null) putExtra(MainActivity.EXTRA_OPEN_ACCOUNT, accountId)
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildViews(
        context: Context,
        accounts: List<Pair<Pair<String, Boolean>, String>>
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_accounts)
        val online = accounts.count { it.first.second }
        views.setTextViewText(
            R.id.widget_summary,
            if (accounts.isEmpty()) "Belum ada akun"
            else "${accounts.size} akun • $online online"
        )
        val rowIds = intArrayOf(R.id.widget_row1, R.id.widget_row2, R.id.widget_row3)
        for (i in rowIds.indices) {
            val account = accounts.getOrNull(i)
            if (account == null) {
                views.setViewVisibility(rowIds[i], View.GONE)
            } else {
                views.setViewVisibility(rowIds[i], View.VISIBLE)
                views.setTextViewText(
                    rowIds[i],
                    (if (account.first.second) "● " else "○ ") + account.first.first
                )
                views.setOnClickPendingIntent(rowIds[i], openIntent(context, account.second, 100 + i))
            }
        }
        views.setOnClickPendingIntent(R.id.widget_root, openIntent(context, null, 1))
        return views
    }

    companion object {
        /** Asks the system to refresh all instances of this widget. */
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = android.content.ComponentName(context, AccountWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(context, AccountWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
