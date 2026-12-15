package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.syncwave.app.R

/**
 * Renders either:
 * - IDLE: flat quiet baseline when no audio track or live video stream is active.
 * - STATIC: real amplitude peaks extracted from a chosen local track.
 * - LIVE: live RMS bars computed directly from active system/video playback PCM frames.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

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
        textSize = 12f * resources.displayMetrics.scaledDensity
    }

    private enum class Mode { IDLE, STATIC, LIVE }

    private var mode = Mode.IDLE
    private var staticPeaks: FloatArray = FloatArray(0)
    private var progressRatio: Float = 0f
    private val liveHistory = FloatArray(48) { 0f }

    fun clearSignal() {
        if (mode == Mode.IDLE) return
        mode = Mode.IDLE
        staticPeaks = FloatArray(0)
        progressRatio = 0f
        liveHistory.fill(0f)
        invalidate()
    }

    fun setStaticPeaks(peaks: FloatArray) {
        if (peaks.isEmpty()) {
            clearSignal()
            return
        }
        mode = Mode.STATIC
        staticPeaks = if (peaks.size >= 64) {
            FloatArray(64) { idx -> peaks[(idx * peaks.size) / 64] }
        } else {
            peaks.copyOf()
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
        val norm = if (rmsValue <= 16) 0f else (rmsValue / 32767f).coerceIn(0.06f, 1f)
        for (i in 0 until liveHistory.size - 1) {
            liveHistory[i] = liveHistory[i + 1]
        }
        liveHistory[liveHistory.size - 1] = norm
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
        val barWidth = maxOf(4f, slot * 0.55f)

        for (i in 0 until count) {
            val raw = bars[i].coerceIn(0f, 1.0f)
            val barHalfH = if (raw <= 0.01f) {
                2f * density
            } else {
                (h * 0.44f) * raw.coerceAtLeast(0.08f)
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
