package com.syncwave.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import com.syncwave.app.sync.ClockSyncProtocol
import java.io.File

class LocalPlayerController(
    private val context: Context,
    private val clockSync: ClockSyncProtocol
) {
    private val scheduler = PlaybackScheduler()
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var userOffsetMs = 0

    var onPreparedCallback: ((durationMs: Int) -> Unit)? = null
    var onCompletionCallback: (() -> Unit)? = null

    fun prepareFromFile(file: File) {
        releasePlayer()
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setDataSource(file.absolutePath)
            setOnPreparedListener {
                isPrepared = true
                onPreparedCallback?.invoke(it.duration)
            }
            setOnCompletionListener { onCompletionCallback?.invoke() }
            prepareAsync()
        }
        mediaPlayer = mp
    }

    fun prepareFromUri(uri: Uri) {
        releasePlayer()
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setDataSource(context, uri)
            setOnPreparedListener {
                isPrepared = true
                onPreparedCallback?.invoke(it.duration)
            }
            setOnCompletionListener { onCompletionCallback?.invoke() }
            prepareAsync()
        }
        mediaPlayer = mp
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
                val now = SystemClock.elapsedRealtime()
                val lateness = now - targetLocalMs
                if (lateness > 250L) {
                    mp.seekTo((positionMs + lateness).toInt(), MediaPlayer.SEEK_CLOSEST)
                    mp.start()
                } else {
                    mp.seekTo(positionMs.toInt(), MediaPlayer.SEEK_CLOSEST)
                    scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                        if (!mp.isPlaying) mp.start()
                    }
                }
            }
            "PAUSE" -> {
                scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                    if (mp.isPlaying) mp.pause()
                }
            }
            "SEEK" -> {
                val wasPlaying = mp.isPlaying
                mp.seekTo(positionMs.toInt(), MediaPlayer.SEEK_CLOSEST)
                if (wasPlaying) {
                    scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                        if (!mp.isPlaying) mp.start()
                    }
                }
            }
            "STOP" -> {
                scheduler.scheduleAtLocalElapsed(targetLocalMs) {
                    if (mp.isPlaying) mp.pause()
                    mp.seekTo(0, MediaPlayer.SEEK_CLOSEST)
                }
            }
        }
    }

    fun setUserOffsetMs(offsetMs: Int) {
        userOffsetMs = offsetMs
    }

    fun setVolume(gain: Float) {
        mediaPlayer?.setVolume(gain, gain)
    }

    fun currentPositionMs(): Int = if (isPrepared) mediaPlayer?.currentPosition ?: 0 else 0
    fun durationMs(): Int = if (isPrepared) mediaPlayer?.duration ?: 0 else 0
    fun isPlaying(): Boolean = isPrepared && (mediaPlayer?.isPlaying == true)

    fun releasePlayer() {
        scheduler.cancelPending()
        isPrepared = false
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
