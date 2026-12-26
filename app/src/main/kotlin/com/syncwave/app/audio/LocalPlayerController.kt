package com.syncwave.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.syncwave.app.model.SpatialZoneRole
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.sync.DriftAction
import com.syncwave.app.util.Constants
import java.io.File
import kotlin.math.abs

data class DriftCorrection(
    val action: DriftAction,
    val speed: Float = 1.0f,
    val holdDurationMs: Long = 0L,
    val driftMs: Long = 0L
)

object LocalSyncDriftMath {
    fun evaluate(driftMs: Long): DriftCorrection {
        val mag = abs(driftMs)
        return when {
            mag <= Constants.SYNC_DRIFT_DEADBAND_MS -> DriftCorrection(
                action = DriftAction.NONE,
                speed = 1.0f,
                holdDurationMs = 0L,
                driftMs = driftMs
            )
            mag <= Constants.SYNC_DRIFT_HARD_SEEK_MS -> {
                val speed = if (driftMs < 0L) 1.02f else 0.98f
                val duration = (mag * 50L).coerceIn(150L, 1_100L)
                DriftCorrection(
                    action = DriftAction.SMOOTH_NUDGE,
                    speed = speed,
                    holdDurationMs = duration,
                    driftMs = driftMs
                )
            }
            else -> DriftCorrection(
                action = DriftAction.HARD_SEEK,
                speed = 1.0f,
                holdDurationMs = 0L,
                driftMs = driftMs
            )
        }
    }
}

class LocalPlayerController(
    private val context: Context,
    private val clockSync: ClockSyncProtocol
) {
    private val scheduler = PlaybackScheduler()
    private val revertHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var userOffsetMs = 0
    private var spatialZoneRole: SpatialZoneRole = SpatialZoneRole.BOOST
    private var masterGain: Float = 1.0f

    @Volatile
    var lastScheduleErrorMs: Long = 0L
        private set

    @Volatile
    var lastLocalDriftMs: Long = 0L
        private set

    @Volatile
    var lastDriftAction: String = "IDLE"
        private set

    @Volatile
    var driftCorrectionCount: Long = 0L
        private set

    @Volatile
    var pausedLocallyOnly: Boolean = false
        private set

    @Volatile
    private var lastHeartbeatHostElapsedMs: Long = 0L
    @Volatile
    private var lastHeartbeatPosMs: Long = 0L
    @Volatile
    private var lastHeartbeatHostPlaying: Boolean = false

    var onPreparedCallback: ((durationMs: Int) -> Unit)? = null
    var onCompletionCallback: (() -> Unit)? = null
    var onErrorCallback: ((message: String) -> Unit)? = null

    fun prepareFromFile(file: File) {
        releasePlayer()
        val mp = MediaPlayer()
        configureMediaPlayer(mp) {
            mp.setDataSource(file.absolutePath)
        }
    }

    fun prepareFromUri(uri: Uri) {
        releasePlayer()
        val mp = MediaPlayer()
        configureMediaPlayer(mp) {
            mp.setDataSource(context, uri)
        }
    }

    fun pauseLocallyOnly() {
        val mp = mediaPlayer ?: return
        if (!isPrepared) return
        pausedLocallyOnly = true
        revertHandler.removeCallbacksAndMessages(null)
        runCatching { if (mp.isPlaying) mp.pause() }
        lastDriftAction = "PAUSED_LOCAL"
    }

    fun resumeAndCatchUp(isHost: Boolean) {
        val mp = mediaPlayer ?: return
        if (!isPrepared) return
        pausedLocallyOnly = false
        if (!isHost && lastHeartbeatHostPlaying && lastHeartbeatHostElapsedMs > 0L) {
            val nowLocalMs = SystemClock.elapsedRealtime()
            val peerRefElapsed = clockSync.toPeerTargetElapsed(lastHeartbeatHostElapsedMs, userOffsetMs)
            val expectedPosMs = (lastHeartbeatPosMs + (nowLocalMs - peerRefElapsed)).coerceAtLeast(0L)
            runCatching {
                applyPlaybackSpeedSafe(mp, 1.0f)
                mp.seekTo(expectedPosMs, MediaPlayer.SEEK_CLOSEST)
                mp.start()
            }
            lastLocalDriftMs = 0L
            lastDriftAction = "LOCAL_CATCHUP"
            return
        }
        runCatching {
            applyPlaybackSpeedSafe(mp, 1.0f)
            if (!mp.isPlaying) mp.start()
        }
        lastDriftAction = "RESUMED"
    }

    fun stopPlayback() {
        pausedLocallyOnly = false
        lastHeartbeatHostPlaying = false
        val mp = mediaPlayer ?: return
        if (!isPrepared) return
        revertHandler.removeCallbacksAndMessages(null)
        scheduler.cancelPending()
        runCatching {
            if (mp.isPlaying) mp.pause()
            mp.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
        }
        lastDriftAction = "STOPPED"
    }

    private fun configureMediaPlayer(mp: MediaPlayer, bindSource: () -> Unit) {
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            bindSource()
            mp.setOnPreparedListener {
                isPrepared = true
                applyEffectiveVolume(mp)
                onPreparedCallback?.invoke(it.duration)
            }
            mp.setOnCompletionListener { onCompletionCallback?.invoke() }
            mp.setOnErrorListener { _, what, extra ->
                releasePlayer()
                onErrorCallback?.invoke("Audio decoder error ($what/$extra)")
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
        }.onFailure { err ->
            runCatching { mp.release() }
            isPrepared = false
            mediaPlayer = null
            onErrorCallback?.invoke(err.message ?: "Unable to open selected audio track")
        }
    }

    fun executeSyncedCommand(command: String, hostTargetTimeMs: Long, positionMs: Long, isHost: Boolean) {
        val mp = mediaPlayer ?: return
        if (!isPrepared) return

        val targetLocalMs = if (isHost) {
            hostTargetTimeMs
        } else {
            clockSync.toPeerTargetElapsed(hostTargetTimeMs, userOffsetMs)
        }

        when (command) {
            "PLAY" -> {
                pausedLocallyOnly = false
                lastHeartbeatHostPlaying = true
                applyPlaybackSpeedSafe(mp, 1.0f)
                val now = SystemClock.elapsedRealtime()
                val lateness = now - targetLocalMs
                if (lateness > 15L) {
                    val catchUpPos = (positionMs + lateness).coerceAtLeast(0L)
                    runCatching {
                        mp.seekTo(catchUpPos, MediaPlayer.SEEK_CLOSEST)
                        mp.start()
                        lastScheduleErrorMs = SystemClock.elapsedRealtime() - targetLocalMs
                    }
                } else {
                    runCatching { mp.seekTo(positionMs, MediaPlayer.SEEK_CLOSEST) }
                    scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                        val started = runCatching {
                            if (!mp.isPlaying) mp.start()
                            true
                        }.getOrDefault(false)
                        if (started) {
                            lastScheduleErrorMs = SystemClock.elapsedRealtime() - targetLocalMs
                        }
                    }
                }
            }
            "PAUSE" -> {
                pausedLocallyOnly = false
                lastHeartbeatHostPlaying = false
                revertHandler.removeCallbacksAndMessages(null)
                scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                    runCatching {
                        if (mp.isPlaying) mp.pause()
                    }
                }
            }
            "SEEK" -> {
                revertHandler.removeCallbacksAndMessages(null)
                val wasPlaying = runCatching { mp.isPlaying }.getOrDefault(false)
                runCatching { mp.seekTo(positionMs, MediaPlayer.SEEK_CLOSEST) }
                if (wasPlaying) {
                    scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                        runCatching {
                            if (!mp.isPlaying) mp.start()
                            lastScheduleErrorMs = SystemClock.elapsedRealtime() - targetLocalMs
                        }
                    }
                }
            }
            "STOP" -> {
                pausedLocallyOnly = false
                lastHeartbeatHostPlaying = false
                revertHandler.removeCallbacksAndMessages(null)
                scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                    runCatching {
                        if (mp.isPlaying) mp.pause()
                        mp.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
                    }
                }
            }
        }
    }

    /**
     * Closed-loop local track drift compensation triggered by periodic Host heartbeats.
     * - |drift| <= 5 ms: deadband (restores 1.0x speed if nudged)
     * - 6..18 ms: temporary 0.98x / 1.02x PlaybackParams speed nudge (API 26+)
     * - > 18 ms: hard SEEK_CLOSEST catch-up
     */
    fun onHostPositionHeartbeat(hostElapsedMs: Long, hostPosMs: Long, hostIsPlaying: Boolean) {
        lastHeartbeatHostElapsedMs = hostElapsedMs
        lastHeartbeatPosMs = hostPosMs
        lastHeartbeatHostPlaying = hostIsPlaying

        val mp = mediaPlayer ?: return
        if (!isPrepared) return

        val playingNow = runCatching { mp.isPlaying }.getOrDefault(false)
        if (!hostIsPlaying) {
            if (playingNow) {
                revertHandler.removeCallbacksAndMessages(null)
                runCatching { mp.pause() }
                lastDriftAction = "PAUSED"
            }
            return
        }
        if (pausedLocallyOnly) {
            lastDriftAction = "PAUSED_LOCAL"
            return
        }

        val nowLocalMs = SystemClock.elapsedRealtime()
        val peerRefElapsed = clockSync.toPeerTargetElapsed(hostElapsedMs, userOffsetMs)
        val expectedPosMs = (hostPosMs + (nowLocalMs - peerRefElapsed)).coerceAtLeast(0L)

        if (!playingNow) {
            runCatching {
                mp.seekTo(expectedPosMs, MediaPlayer.SEEK_CLOSEST)
                mp.start()
            }
            lastLocalDriftMs = 0L
            lastDriftAction = "RESUME_SEEK"
            driftCorrectionCount++
            return
        }

        val actualPosMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(expectedPosMs)
        val driftMs = actualPosMs - expectedPosMs
        lastLocalDriftMs = driftMs

        val correction = LocalSyncDriftMath.evaluate(driftMs)
        when (correction.action) {
            DriftAction.NONE -> {
                revertHandler.removeCallbacksAndMessages(null)
                applyPlaybackSpeedSafe(mp, 1.0f)
                lastDriftAction = "DEADBAND"
            }
            DriftAction.SMOOTH_NUDGE -> {
                revertHandler.removeCallbacksAndMessages(null)
                if (applyPlaybackSpeedSafe(mp, correction.speed)) {
                    driftCorrectionCount++
                    lastDriftAction = "NUDGE_${correction.speed}x"
                    revertHandler.postDelayed({
                        val active = mediaPlayer ?: return@postDelayed
                        if (isPrepared && runCatching { active.isPlaying }.getOrDefault(false)) {
                            applyPlaybackSpeedSafe(active, 1.0f)
                        }
                    }, correction.holdDurationMs)
                } else if (abs(driftMs) > 12L) {
                    runCatching { mp.seekTo(expectedPosMs, MediaPlayer.SEEK_CLOSEST) }
                    driftCorrectionCount++
                    lastDriftAction = "FALLBACK_SEEK"
                }
            }
            DriftAction.HARD_SEEK -> {
                revertHandler.removeCallbacksAndMessages(null)
                applyPlaybackSpeedSafe(mp, 1.0f)
                runCatching { mp.seekTo(expectedPosMs, MediaPlayer.SEEK_CLOSEST) }
                driftCorrectionCount++
                lastDriftAction = "HARD_SEEK"
            }
        }
    }

    private fun applyPlaybackSpeedSafe(mp: MediaPlayer, speed: Float): Boolean {
        return runCatching {
            val params = mp.playbackParams
            if (abs(params.speed - speed) > 0.001f) {
                params.speed = speed
                mp.playbackParams = params
            }
            true
        }.getOrDefault(false)
    }

    fun setUserOffsetMs(offsetMs: Int) {
        userOffsetMs = offsetMs
    }

    fun setVolume(gain: Float) {
        masterGain = gain.coerceIn(0.0f, 1.0f)
        mediaPlayer?.let { applyEffectiveVolume(it) }
    }

    fun setSpatialZoneRole(role: SpatialZoneRole) {
        spatialZoneRole = role
        mediaPlayer?.let { applyEffectiveVolume(it) }
    }

    private fun applyEffectiveVolume(mp: MediaPlayer) {
        val (lMul, rMul) = when (spatialZoneRole) {
            SpatialZoneRole.LEFT -> 1.0f to 0.12f
            SpatialZoneRole.RIGHT -> 0.12f to 1.0f
            SpatialZoneRole.BOOST, SpatialZoneRole.MONO -> 1.0f to 1.0f
        }
        runCatching { mp.setVolume(masterGain * lMul, masterGain * rMul) }
    }

    fun currentPositionMs(): Int = if (isPrepared) runCatching { mediaPlayer?.currentPosition ?: 0 }.getOrDefault(0) else 0
    fun durationMs(): Int = if (isPrepared) runCatching { mediaPlayer?.duration ?: 0 }.getOrDefault(0) else 0
    fun isPlaying(): Boolean = isPrepared && runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)

    fun releasePlayer() {
        revertHandler.removeCallbacksAndMessages(null)
        scheduler.cancelPending()
        isPrepared = false
        pausedLocallyOnly = false
        lastHeartbeatHostElapsedMs = 0L
        lastHeartbeatPosMs = 0L
        lastHeartbeatHostPlaying = false
        lastLocalDriftMs = 0L
        lastScheduleErrorMs = 0L
        lastDriftAction = "IDLE"
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    fun destroy() {
        releasePlayer()
        scheduler.release()
    }
}
