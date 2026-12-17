package com.syncwave.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.ui.MainShellActivity

class SyncWaveTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainShellActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                101,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val mesh = (application as? SyncWaveApplication)?.meshManager
        val code = mesh?.currentTeamCode.orEmpty()
        if (code.isNotBlank()) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "ROOM-$code"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val peers = mesh?.getPeerSnapshot()?.size ?: 0
                tile.subtitle = if (mesh?.isHost == true) {
                    "Hosting • $peers peers"
                } else {
                    "Listening Live"
                }
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.app_name)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Open SyncWave"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, SyncWaveTileService::class.java)
                )
            }
        }
    }
}
