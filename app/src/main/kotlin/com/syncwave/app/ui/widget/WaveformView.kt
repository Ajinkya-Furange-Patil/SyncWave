package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import kotlin.math.sqrt

/**
 * Renders either:
 * - IDLE: flat quiet baseline when no audio track or live video stream is active.
 * - STATIC: real amplitude peaks extracted from a chosen local track.
 * - LIVE: paced, long-window live RMS bars computed directly from active system/video playback PCM frames.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        private const val BAR_COUNT = 72
        private const val LIVE_STEP_INTERVAL_MS = 140L
    }

    private val density = resources.displayMetrics.density

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        style = Paint.Style.FILL
    }
    private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        style = Paint.Style.FILL
    }
    private val idleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val idleHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_text_secondary)
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
    }

    private enum class Mode { IDLE, STATIC, LIVE }

    private var mode = Mode.IDLE
    private var staticPeaks: FloatArray = FloatArray(0)
    private var progressRatio: Float = 0f
    private val liveHistory = FloatArray(BAR_COUNT) { 0f }
    private var pendingPeakNorm = 0f
    private var lastStepTimeMs = 0L

    fun clearSignal() {
        if (mode == Mode.IDLE) return
        mode = Mode.IDLE
        staticPeaks = FloatArray(0)
        progressRatio = 0f
        liveHistory.fill(0f)
        pendingPeakNorm = 0f
        lastStepTimeMs = 0L
        invalidate()
    }

    fun setStaticPeaks(peaks: FloatArray) {
        if (peaks.isEmpty()) {
            clearSignal()
            return
        }
        mode = Mode.STATIC
        staticPeaks = if (peaks.size >= BAR_COUNT) {
            FloatArray(BAR_COUNT) { idx ->
                val raw = peaks[(idx * peaks.size) / BAR_COUNT].coerceIn(0f, 1f)
                sqrt(raw).coerceIn(0.10f, 1f)
            }
        } else {
            FloatArray(peaks.size) { idx ->
                val raw = peaks[idx].coerceIn(0f, 1f)
                sqrt(raw).coerceIn(0.10f, 1f)
            }
        }
        invalidate()
    }

    fun setProgressRatio(ratio: Float) {
        if (staticPeaks.isEmpty()) return
        mode = Mode.STATIC
        progressRatio = ratio.coerceIn(0f, 1f)
        invalidate()
    }

    fun pushLivePeakRms(rmsValue: Int) {
        mode = Mode.LIVE
        val norm = if (rmsValue <= 16) {
            0f
        } else {
            val linear = (rmsValue / 12000f).coerceIn(0f, 1f)
            sqrt(linear).coerceIn(0.14f, 1f)
        }
        pendingPeakNorm = maxOf(pendingPeakNorm, norm)

        val now = SystemClock.uptimeMillis()
        if (lastStepTimeMs != 0L && (now - lastStepTimeMs) < LIVE_STEP_INTERVAL_MS) {
            return
        }
        lastStepTimeMs = now

        val prev = liveHistory[liveHistory.size - 1]
        val smoothed = if (pendingPeakNorm <= 0.01f && prev <= 0.08f) {
            0f
        } else {
            (0.72f * pendingPeakNorm + 0.28f * prev).coerceIn(0f, 1f)
        }
        pendingPeakNorm = 0f

        for (i in 0 until liveHistory.size - 1) {
            liveHistory[i] = liveHistory[i + 1]
        }
        liveHistory[liveHistory.size - 1] = smoothed
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val centerY = h / 2f

        if (mode == Mode.IDLE) {
            val pad = 16f * density
            canvas.drawLine(pad, centerY, w - pad, centerY, idleLinePaint)
            canvas.drawText(
                context.getString(R.string.waveform_idle_hint),
                w / 2f,
                centerY - 14f * density,
                idleHintPaint
            )
            return
        }

        val bars = if (mode == Mode.LIVE) liveHistory else staticPeaks
        if (bars.isEmpty()) return

        val count = bars.size
        val slot = w / count
        val barWidth = maxOf(3.5f, slot * 0.58f)

        for (i in 0 until count) {
            val raw = bars[i].coerceIn(0f, 1.0f)
            val barHalfH = if (raw <= 0.01f) {
                2.5f * density
            } else {
                (h * 0.46f) * raw.coerceAtLeast(0.10f)
            }
            val left = i * slot + (slot - barWidth) / 2f
            val right = left + barWidth
            val paint = if (mode == Mode.LIVE) {
                if (raw > 0.01f) activePaint else inactivePaint
            } else if (i.toFloat() / count <= progressRatio) {
                activePaint
            } else {
                inactivePaint
            }
            canvas.drawRoundRect(
                left,
                centerY - barHalfH,
                right,
                centerY + barHalfH,
                barWidth / 2f,
                barWidth / 2f,
                paint
            )
        }
    }
}
