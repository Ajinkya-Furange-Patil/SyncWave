package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.syncwave.app.R

/**
 * Compact oscilloscope-style matched-filter pulse viewer used during Acoustic Calibration
 * & Sync Verification (Phase 11.5).
 */
class CalibrationScopeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var envelope = FloatArray(48) { 0.08f }
    private var peakIndex = -1

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    private val tracePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_status_ready)
        style = Paint.Style.FILL
    }

    private val tracePath = Path()

    fun setEnvelope(values: FloatArray, highlightPeak: Int = -1) {
        envelope = if (values.isEmpty()) FloatArray(48) { 0.08f } else values.copyOf()
        peakIndex = highlightPeak.coerceIn(-1, envelope.lastIndex)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || envelope.isEmpty()) return

        val midY = h * 0.85f
        canvas.drawLine(0f, midY, w, midY, gridPaint)
        canvas.drawLine(w * 0.5f, 8f, w * 0.5f, midY, gridPaint)

        tracePath.reset()
        val stepX = w / (envelope.size - 1).coerceAtLeast(1)
        var autoPeakIdx = 0
        var maxV = -1f
        for (i in envelope.indices) {
            val v = envelope[i].coerceIn(0.05f, 1.0f)
            if (v > maxV) {
                maxV = v
                autoPeakIdx = i
            }
            val x = i * stepX
            val y = midY - v * (h * 0.72f)
            if (i == 0) tracePath.moveTo(x, y) else tracePath.lineTo(x, y)
        }
        canvas.drawPath(tracePath, tracePaint)

        val shownPeak = if (peakIndex >= 0) peakIndex else autoPeakIdx
        if (maxV > 0.2f && shownPeak in envelope.indices) {
            val px = shownPeak * stepX
            val py = midY - envelope[shownPeak].coerceIn(0.05f, 1.0f) * (h * 0.72f)
            canvas.drawCircle(px, py, 9f, peakPaint)
        }
    }
}
