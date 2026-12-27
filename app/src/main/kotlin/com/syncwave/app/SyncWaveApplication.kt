package com.syncwave.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.syncwave.app.data.SessionDao
import com.syncwave.app.data.TeamDbHelper
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.util.Constants
import com.syncwave.app.util.SyncWaveNotifier

class SyncWaveApplication : Application() {

    lateinit var dbHelper: TeamDbHelper
        private set
    lateinit var sessionDao: SessionDao
        private set
    lateinit var cacheManager: TrackCacheManager
        private set
    lateinit var meshManager: SyncWaveMeshManager
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        SyncWaveNotifier.registerLifecycleTracker(this)
        dbHelper = TeamDbHelper(this)
        sessionDao = SessionDao(dbHelper)
        cacheManager = TrackCacheManager(this)
        meshManager = SyncWaveMeshManager(this, sessionDao, cacheManager)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.NOTIF_CHANNEL_ID,
                "SyncWave Background Audio",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps offline synchronized audio active in background"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
        SyncWaveNotifier.ensureAlertChannel(this)
    }
}
