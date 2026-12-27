package com.syncwave.app.util

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import com.syncwave.app.mesh.PendingDjRequest
import com.syncwave.app.mesh.PendingJoinRequest
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.ui.MainShellActivity

/**
 * Posts high-priority background notifications for Host approval requests
 * (DJ turn, Pause Everyone, Room Join) and Peer/Host events the user would
 * otherwise miss while SyncWave is in the background or screen is off.
 */
object SyncWaveNotifier {

    const val ACTION_APPROVE_DJ = "com.syncwave.app.ACTION_APPROVE_DJ"
    const val ACTION_DECLINE_DJ = "com.syncwave.app.ACTION_DECLINE_DJ"
    const val ACTION_APPROVE_PAUSE_ALL = "com.syncwave.app.ACTION_APPROVE_PAUSE_ALL"
    const val ACTION_DECLINE_PAUSE_ALL = "com.syncwave.app.ACTION_DECLINE_PAUSE_ALL"
    const val ACTION_APPROVE_JOIN = "com.syncwave.app.ACTION_APPROVE_JOIN"
    const val ACTION_DECLINE_JOIN = "com.syncwave.app.ACTION_DECLINE_JOIN"

    const val EXTRA_ENDPOINT_ID = "endpoint_id"
    const val OPEN_ACTION_DJ_CHOOSER = "OPEN_DJ_CHOOSER"

    @Volatile
    private var startedActivityCount: Int = 0

    @Volatile
    var isAppInForeground: Boolean = false
        private set

    fun registerLifecycleTracker(app: Application) {
        startedActivityCount = 0
        isAppInForeground = false
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount += 1
                isAppInForeground = startedActivityCount > 0
            }

            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                isAppInForeground = startedActivityCount > 0
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    @androidx.annotation.VisibleForTesting
    internal fun setForegroundForTest(inForeground: Boolean) {
        isAppInForeground = inForeground
        startedActivityCount = if (inForeground) 1 else 0
    }

    fun ensureAlertChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(Constants.NOTIF_ALERT_CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                Constants.NOTIF_ALERT_CHANNEL_ID,
                "Room Requests & Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for join, DJ turn, pause requests, and room updates while in background"
                enableVibration(true)
                setShowBadge(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun notifyDjRequest(
        context: Context,
        request: PendingDjRequest,
        roomCode: String,
        force: Boolean = false
    ): Boolean {
        if (!force && isAppInForeground) return false
        val title = if (roomCode.isNotBlank()) "DJ Request • ROOM-$roomCode" else "DJ Request"
        val message = "${request.deviceName} wants a turn playing"
        val approve = serviceActionIntent(context, 4201, ACTION_APPROVE_DJ)
        val decline = serviceActionIntent(context, 4202, ACTION_DECLINE_DJ)
        return post(
            context = context,
            notifId = Constants.NOTIF_ID_DJ_REQUEST,
            title = title,
            message = message,
            targetTab = "TEAM",
            actions = listOf(
                NotificationCompat.Action(0, "Allow", approve),
                NotificationCompat.Action(0, "No", decline)
            )
        )
    }

    fun notifyPauseAllRequest(
        context: Context,
        requesterId: String,
        deviceName: String,
        roomCode: String,
        force: Boolean = false
    ): Boolean {
        if (!force && isAppInForeground) return false
        val title = if (roomCode.isNotBlank()) "Pause Request • ROOM-$roomCode" else "Pause Request"
        val message = "$deviceName wants to pause music for everyone"
        val approve = serviceActionIntent(context, 4203, ACTION_APPROVE_PAUSE_ALL, requesterId)
        val decline = serviceActionIntent(context, 4204, ACTION_DECLINE_PAUSE_ALL, requesterId)
        return post(
            context = context,
            notifId = Constants.NOTIF_ID_PAUSE_REQUEST,
            title = title,
            message = message,
            targetTab = "TEAM",
            actions = listOf(
                NotificationCompat.Action(0, "Pause All", approve),
                NotificationCompat.Action(0, "Keep Playing", decline)
            )
        )
    }

    fun notifyJoinRequest(
        context: Context,
        request: PendingJoinRequest,
        roomCode: String,
        force: Boolean = false
    ): Boolean {
        if (!force && isAppInForeground) return false
        val title = if (roomCode.isNotBlank()) "Join Request • ROOM-$roomCode" else "Join Request"
        val message = "${request.deviceName} wants to join your room"
        val approve = serviceActionIntent(context, 4205, ACTION_APPROVE_JOIN, request.endpointId)
        val decline = serviceActionIntent(context, 4206, ACTION_DECLINE_JOIN, request.endpointId)
        return post(
            context = context,
            notifId = Constants.NOTIF_ID_JOIN_REQUEST,
            title = title,
            message = message,
            targetTab = "TEAM",
            actions = listOf(
                NotificationCompat.Action(0, "Allow", approve),
                NotificationCompat.Action(0, "Decline", decline)
            )
        )
    }

    fun notifyDjDecision(
        context: Context,
        approved: Boolean,
        reason: String,
        force: Boolean = false
    ): Boolean {
        if (!force && isAppInForeground) return false
        return if (approved) {
            post(
                context = context,
                notifId = Constants.NOTIF_ID_DJ_DECISION,
                title = "It's your turn to play!",
                message = "Host approved your DJ turn. Tap to pick your audio source.",
                targetTab = "STUDIO",
                openAction = OPEN_ACTION_DJ_CHOOSER
            )
        } else {
            val body = reason.ifBlank { "Request declined" }
            post(
                context = context,
                notifId = Constants.NOTIF_ID_DJ_DECISION,
                title = "Turn request update",
                message = body,
                targetTab = "TEAM"
            )
        }
    }

    fun notifyRoomEvent(
        context: Context,
        title: String,
        message: String,
        targetTab: String = "TEAM",
        notifId: Int = Constants.NOTIF_ID_ROOM_EVENT,
        openAction: String? = null,
        force: Boolean = false
    ): Boolean {
        if (!force && isAppInForeground) return false
        return post(
            context = context,
            notifId = notifId,
            title = title,
            message = message,
            targetTab = targetTab,
            openAction = openAction
        )
    }

    fun cancel(context: Context, notifId: Int) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
        }
    }

    fun cancelAllRoomAlerts(context: Context) {
        val nm = runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull() ?: return
        runCatching {
            nm.cancel(Constants.NOTIF_ID_DJ_REQUEST)
            nm.cancel(Constants.NOTIF_ID_PAUSE_REQUEST)
            nm.cancel(Constants.NOTIF_ID_JOIN_REQUEST)
            nm.cancel(Constants.NOTIF_ID_DJ_DECISION)
        }
    }

    private fun post(
        context: Context,
        notifId: Int,
        title: String,
        message: String,
        targetTab: String,
        openAction: String? = null,
        actions: List<NotificationCompat.Action> = emptyList()
    ): Boolean {
        if (!canPostNotifications(context)) return false
        ensureAlertChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val openIntent = Intent(context, MainShellActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("tab", targetTab)
            if (!openAction.isNullOrBlank()) {
                putExtra("action", openAction)
            }
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, Constants.NOTIF_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_studio)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
        actions.forEach { builder.addAction(it) }
        return runCatching {
            nm.notify(notifId, builder.build())
            true
        }.getOrDefault(false)
    }

    private fun serviceActionIntent(
        context: Context,
        requestCode: Int,
        action: String,
        endpointId: String? = null
    ): PendingIntent {
        val intent = Intent(context, SyncWaveCoreService::class.java).apply {
            this.action = action
            if (!endpointId.isNullOrBlank()) {
                putExtra(EXTRA_ENDPOINT_ID, endpointId)
            }
        }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
