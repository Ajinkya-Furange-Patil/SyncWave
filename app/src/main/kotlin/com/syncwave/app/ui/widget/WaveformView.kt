package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import kotlin.math.sin

class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        style = Paint.Style.FILL
    }
    private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        style = Paint.Style.FILL
    }

    private var staticPeaks: FloatArray = FloatArray(64) { i ->
        (0.25f + 0.55f * kotlin.math.abs(sin(i * 0.32f)))
    }
    private var progressRatio: Float = 0.35f
    private var liveLevel: Float = 0f
    private var liveHistory = FloatArray(48) { 0.15f }
    private var isLiveMode = false

    fun setStaticPeaks(peaks: FloatArray) {
        isLiveMode = false
        staticPeaks = if (peaks.size >= 64) {
            FloatArray(64) { idx -> peaks[(idx * peaks.size) / 64] }
        } else {
            peaks
        }
        invalidate()
    }

    fun setProgressRatio(ratio: Float) {
        isLiveMode = false
        progressRatio = ratio.coerceIn(0f, 1f)
        invalidate()
    }

    fun pushLivePeakRms(rmsValue: Int) {
        isLiveMode = true
        liveLevel = (rmsValue / 32767f).coerceIn(0.08f, 1f)
        for (i in 0 until liveHistory.size - 1) {
            liveHistory[i] = liveHistory[i + 1]
        }
        liveHistory[liveHistory.size - 1] = liveLevel
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bars = if (isLiveMode) liveHistory else staticPeaks
        if (bars.isEmpty()) return

        val count = bars.size
        val w = width.toFloat()
        val h = height.toFloat()
        val slot = w / count
        val barWidth = maxOf(4f, slot * 0.55f)
        val centerY = h / 2f

        for (i in 0 until count) {
            val amp = bars[i].coerceIn(0.1f, 1.0f)
            val barHalfH = (h * 0.44f) * amp
            val left = i * slot + (slot - barWidth) / 2f
            val right = left + barWidth
            val paint = if (isLiveMode || i.toFloat() / count <= progressRatio) {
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
