package com.syncwave.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.ui.MainShellActivity

class SyncWaveWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context))
        }
    }

    companion object {
        fun refreshAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = runCatching { AppWidgetManager.getInstance(appCtx) }.getOrNull() ?: return
            val ids = runCatching {
                mgr.getAppWidgetIds(ComponentName(appCtx, SyncWaveWidgetProvider::class.java))
            }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val rv = buildRemoteViews(appCtx)
            for (id in ids) {
                mgr.updateAppWidget(id, rv)
            }
        }

        fun buildRemoteViews(context: Context): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_syncwave)
            val mesh = (context.applicationContext as? SyncWaveApplication)?.meshManager
            val code = mesh?.currentTeamCode.orEmpty()
            val peers = mesh?.getPeerSnapshot().orEmpty()

            if (code.isNotBlank()) {
                val roleLabel = if (mesh?.isHost == true) "Hosting" else "Listening"
                rv.setTextViewText(R.id.tvWidgetTitle, "ROOM-$code • $roleLabel")
                val rtt = peers.map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
                    ?: mesh?.clockSync?.lastRttMs ?: 0L
                val sub = if (rtt > 0L) {
                    "${peers.size + 1} phones • ${rtt} ms sync"
                } else {
                    "${peers.size + 1} phones connected"
                }
                rv.setTextViewText(R.id.tvWidgetSub, sub)
                rv.setViewVisibility(R.id.btnWidgetStop, View.VISIBLE)
            } else {
                rv.setTextViewText(R.id.tvWidgetTitle, context.getString(R.string.app_name))
                rv.setTextViewText(R.id.tvWidgetSub, context.getString(R.string.widget_idle_sub))
                rv.setViewVisibility(R.id.btnWidgetStop, View.GONE)
            }

            val openIntent = Intent(context, MainShellActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val openPi = PendingIntent.getActivity(
                context,
                201,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.widgetRoot, openPi)
            rv.setOnClickPendingIntent(R.id.btnWidgetOpen, openPi)

            val stopIntent = Intent(context, SyncWaveCoreService::class.java).apply {
                action = SyncWaveCoreService.ACTION_STOP_SYNC
            }
            val stopPi = PendingIntent.getForegroundService(
                context,
                202,
                stopIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.btnWidgetStop, stopPi)

            return rv
        }
    }
}
