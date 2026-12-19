package com.syncwave.app.audio

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.locks.LockSupport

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
        val maxWaitStop = SystemClock.elapsedRealtime() + 8L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val rem = targetElapsedMs - now
            if (rem <= 0L || now >= maxWaitStop) break
            // Sleep without busy-burning CPU when > 1 ms remains; sub-millisecond final align
            if (rem > 1L) {
                LockSupport.parkNanos((rem - 1L) * 500_000L)
            } else {
                Thread.yield()
            }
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
