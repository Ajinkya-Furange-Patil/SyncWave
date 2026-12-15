package com.syncwave.app.audio

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock

class PlaybackScheduler {

    private val thread = HandlerThread("SyncWaveScheduler", Process.THREAD_PRIORITY_URGENT_AUDIO).apply {
        start()
    }
    private val handler = Handler(thread.looper)

    fun scheduleAtLocalElapsed(targetLocalElapsedMs: Long, action: () -> Unit) {
        cancelPending()
        val now = SystemClock.elapsedRealtime()
        val remaining = targetLocalElapsedMs - now
        if (remaining <= 4L) {
            handler.post {
                spinWaitUntil(targetLocalElapsedMs)
                action()
            }
        } else {
            handler.postDelayed({
                spinWaitUntil(targetLocalElapsedMs)
                action()
            }, remaining - 3L)
        }
    }

    private fun spinWaitUntil(targetElapsedMs: Long) {
        val maxSpinStop = SystemClock.elapsedRealtime() + 8L
        while (SystemClock.elapsedRealtime() < targetElapsedMs &&
            SystemClock.elapsedRealtime() < maxSpinStop
        ) {
            // Sub-3ms precision spin loop
        }
    }

    fun cancelPending() {
        handler.removeCallbacksAndMessages(null)
    }

    fun release() {
        cancelPending()
        thread.quitSafely()
    }
}
