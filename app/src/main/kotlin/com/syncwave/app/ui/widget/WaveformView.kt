package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import kotlin.math.ln
import kotlin.math.sin

/**
 * Renders real-audio waveforms without vertical brick-wall clipping:
 * - IDLE: flat quiet baseline when no audio track or live stream is active.
 * - STATIC: real decoded PCM RMS contour of the selected track with played vs upcoming progress tint.
 * - LIVE: adaptive auto-gain dB-scaled wave envelope from live PCM frames with organic Bezier curves.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        private const val POINT_COUNT = 64
        private const val LIVE_STEP_INTERVAL_MS = 95L
        private const val NOISE_FLOOR = 24
        private const val MIN_CEILING = 7_500f
        private const val INITIAL_CEILING = 18_000f
        private const val MAX_CEILING = 32_768f
    }

    private val density = resources.displayMetrics.density

    private val activeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        alpha = 68
        style = Paint.Style.FILL
    }
    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val activeRibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        alpha = 185
        style = Paint.Style.FILL
    }
    private val inactiveFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        alpha = 120
        style = Paint.Style.FILL
    }
    private val inactiveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_border_subtle)
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val inactiveRibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val waveFillPath = Path()
    private val topEdgePath = Path()
    private val bottomEdgePath = Path()

    private enum class Mode { IDLE, STATIC, LIVE }

    private var mode = Mode.IDLE
    private var staticPeaks: FloatArray = FloatArray(0)
    private var progressRatio: Float = 0f
    private val liveHistory = FloatArray(POINT_COUNT) { 0f }
    private var stepEnergyAccum = 0f
    private var stepEnergyCount = 0
    private var adaptiveCeiling = INITIAL_CEILING
    private var lastStepTimeMs = 0L

    @androidx.annotation.VisibleForTesting
    internal fun snapshotLiveLevels(): FloatArray = liveHistory.copyOf()

    fun clearSignal() {
        if (mode == Mode.IDLE) return
        mode = Mode.IDLE
        staticPeaks = FloatArray(0)
        progressRatio = 0f
        liveHistory.fill(0f)
        stepEnergyAccum = 0f
        stepEnergyCount = 0
        adaptiveCeiling = INITIAL_CEILING
        lastStepTimeMs = 0L
        invalidate()
    }

    fun setStaticPeaks(peaks: FloatArray) {
        if (peaks.isEmpty()) {
            clearSignal()
            return
        }
        mode = Mode.STATIC
        staticPeaks = if (peaks.size >= POINT_COUNT) {
            FloatArray(POINT_COUNT) { idx ->
                val raw = peaks[(idx * peaks.size) / POINT_COUNT].coerceIn(0f, 1f)
                raw.coerceIn(0.08f, 0.88f)
            }
        } else {
            FloatArray(peaks.size) { idx ->
                peaks[idx].coerceIn(0.08f, 0.88f)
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
        val clamped = rmsValue.coerceAtLeast(0).toFloat()
        if (clamped > NOISE_FLOOR) {
            adaptiveCeiling = if (clamped > adaptiveCeiling) {
                (0.35f * clamped + 0.65f * adaptiveCeiling).coerceAtMost(MAX_CEILING)
            } else {
                (0.985f * adaptiveCeiling + 0.015f * clamped).coerceAtLeast(MIN_CEILING)
            }
            stepEnergyAccum += clamped
        }
        stepEnergyCount++

        val now = SystemClock.uptimeMillis()
        if (lastStepTimeMs != 0L && (now - lastStepTimeMs) < LIVE_STEP_INTERVAL_MS) {
            return
        }
        lastStepTimeMs = now

        val avgLevel = if (stepEnergyCount > 0) stepEnergyAccum / stepEnergyCount else 0f
        stepEnergyAccum = 0f
        stepEnergyCount = 0

        val norm = if (avgLevel <= NOISE_FLOOR) {
            0f
        } else {
            val ratio = (avgLevel / adaptiveCeiling).coerceIn(0f, 1.35f)
            val logScaled = (ln(1.0 + 4.5 * ratio) / ln(1.0 + 4.5 * 1.35)).toFloat()
            (0.07f + 0.77f * logScaled).coerceIn(0.07f, 0.84f)
        }

        val prev = liveHistory[liveHistory.size - 1]
        val smoothed = if (norm <= 0.01f && prev <= 0.05f) {
            0f
        } else if (norm >= prev) {
            (0.58f * norm + 0.42f * prev).coerceIn(0f, 0.86f)
        } else {
            (0.42f * norm + 0.58f * prev).coerceIn(0f, 0.86f)
        }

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

        val points = if (mode == Mode.LIVE) liveHistory else staticPeaks
        if (points.isEmpty()) return

        val padX = 8f * density
        val usableW = (w - padX * 2f).coerceAtLeast(1f)
        val count = points.size
        val stepX = if (count > 1) usableW / (count - 1) else usableW
        val maxHalfAmp = h * 0.38f

        val xs = FloatArray(count)
        val ys = FloatArray(count)
        for (i in 0 until count) {
            xs[i] = padX + i * stepX
            val raw = points[i].coerceIn(0f, 0.88f)
            // Natural edge taper near left/right borders keeps the waveform floating cleanly
            val edgeTaper = if (count >= 8) {
                val u = i.toFloat() / (count - 1).toFloat()
                (0.75f + 0.25f * sin(u * Math.PI).toFloat())
            } else 1f
            ys[i] = if (raw <= 0.01f) {
                2f * density
            } else {
                (maxHalfAmp * raw * edgeTaper).coerceAtLeast(4f * density)
            }
        }

        if (mode == Mode.LIVE) {
            drawWaveSegment(canvas, xs, ys, centerY, 0, count - 1, isActive = true)
        } else {
            val splitIdx = (progressRatio * (count - 1)).toInt().coerceIn(0, count - 1)
            if (splitIdx < count - 1) {
                drawWaveSegment(canvas, xs, ys, centerY, splitIdx, count - 1, isActive = false)
            }
            if (splitIdx > 0 || progressRatio > 0f) {
                drawWaveSegment(canvas, xs, ys, centerY, 0, splitIdx, isActive = true)
            }
        }

        // Delicate rounded wave ribs aligned cleanly beneath the curve (non-clipped organic look)
        val ribWidth = maxOf(2.0f * density, (stepX * 0.34f).coerceAtMost(3.5f * density))
        for (i in 0 until count) {
            val raw = points[i]
            val half = ys[i] * 0.86f
            val isLit = if (mode == Mode.LIVE) {
                raw > 0.01f
            } else {
                i.toFloat() / count <= progressRatio
            }
            val ribPaint = if (isLit) activeRibPaint else inactiveRibPaint
            canvas.drawRoundRect(
                xs[i] - ribWidth / 2f,
                centerY - half,
                xs[i] + ribWidth / 2f,
                centerY + half,
                ribWidth / 2f,
                ribWidth / 2f,
                ribPaint
            )
        }
    }

    private fun drawWaveSegment(
        canvas: Canvas,
        xs: FloatArray,
        ys: FloatArray,
        centerY: Float,
        startIdx: Int,
        endIdx: Int,
        isActive: Boolean
    ) {
        if (endIdx <= startIdx) return
        topEdgePath.reset()
        bottomEdgePath.reset()
        waveFillPath.reset()

        topEdgePath.moveTo(xs[startIdx], centerY - ys[startIdx])
        waveFillPath.moveTo(xs[startIdx], centerY - ys[startIdx])
        for (i in startIdx until endIdx) {
            val midX = (xs[i] + xs[i + 1]) / 2f
            val cY1 = centerY - ys[i]
            val cY2 = centerY - ys[i + 1]
            topEdgePath.cubicTo(midX, cY1, midX, cY2, xs[i + 1], cY2)
            waveFillPath.cubicTo(midX, cY1, midX, cY2, xs[i + 1], cY2)
        }

        bottomEdgePath.moveTo(xs[endIdx], centerY + ys[endIdx])
        waveFillPath.lineTo(xs[endIdx], centerY + ys[endIdx])
        for (i in endIdx downTo startIdx + 1) {
            val midX = (xs[i] + xs[i - 1]) / 2f
            val cY1 = centerY + ys[i]
            val cY2 = centerY + ys[i - 1]
            bottomEdgePath.cubicTo(midX, cY1, midX, cY2, xs[i - 1], cY2)
            waveFillPath.cubicTo(midX, cY1, midX, cY2, xs[i - 1], cY2)
        }
        waveFillPath.close()

        canvas.drawPath(waveFillPath, if (isActive) activeFillPaint else inactiveFillPaint)
        canvas.drawPath(topEdgePath, if (isActive) activeStrokePaint else inactiveStrokePaint)
        canvas.drawPath(bottomEdgePath, if (isActive) activeStrokePaint else inactiveStrokePaint)
    }
}
