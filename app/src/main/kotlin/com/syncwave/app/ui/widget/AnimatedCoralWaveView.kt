package com.syncwave.app.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws smooth layered coral waves in an endless loop with continuously drifting,
 * randomized multi-harmonic motion so the crests never repeat in a fixed rigid pattern.
 */
class AnimatedCoralWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class WaveHarmonic(
        val frequency: Float,
        var amplitude: Float,
        var targetAmplitude: Float,
        var speed: Float,
        var targetSpeed: Float,
        var phase: Float,
        var nextRetargetMs: Long
    )

    private val density = resources.displayMetrics.density
    private val rng = Random(SystemClock.uptimeMillis() xor hashCode().toLong())

    private val softWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33EB5A47
        style = Paint.Style.FILL
    }

    private val backWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66EB5A47
        style = Paint.Style.FILL
    }

    private val frontWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_primary)
        style = Paint.Style.FILL
    }

    private val waveLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.sw_coral_dark)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }

    private val softPath = Path()
    private val backPath = Path()
    private val frontPath = Path()
    private val linePath = Path()

    private val twoPi = (2.0 * PI).toFloat()

    // Non-integer harmonic frequencies prevent visible repetition across the screen width
    private val frontHarmonics = createHarmonics(
        freqs = floatArrayOf(1.13f, 2.07f, 3.31f),
        baseAmps = floatArrayOf(0.58f, 0.28f, 0.14f),
        baseSpeeds = floatArrayOf(1.05f, 1.58f, -0.82f)
    )
    private val backHarmonics = createHarmonics(
        freqs = floatArrayOf(0.89f, 1.73f, 2.81f),
        baseAmps = floatArrayOf(0.54f, 0.30f, 0.16f),
        baseSpeeds = floatArrayOf(-0.78f, 1.32f, 1.85f)
    )
    private val softHarmonics = createHarmonics(
        freqs = floatArrayOf(0.71f, 1.49f, 2.41f),
        baseAmps = floatArrayOf(0.60f, 0.26f, 0.14f),
        baseSpeeds = floatArrayOf(0.64f, -1.04f, 1.42f)
    )

    private var lastFrameMs = 0L
    private var animator: ValueAnimator? = null

    private fun createHarmonics(
        freqs: FloatArray,
        baseAmps: FloatArray,
        baseSpeeds: FloatArray
    ): Array<WaveHarmonic> {
        val now = SystemClock.uptimeMillis()
        return Array(freqs.size) { i ->
            val amp = baseAmps[i] * rng.nextFloat().let { 0.72f + it * 0.56f }
            val spd = baseSpeeds[i] * rng.nextFloat().let { 0.75f + it * 0.50f }
            WaveHarmonic(
                frequency = freqs[i] * (0.94f + rng.nextFloat() * 0.12f),
                amplitude = amp,
                targetAmplitude = amp,
                speed = spd,
                targetSpeed = spd,
                phase = rng.nextFloat() * twoPi,
                nextRetargetMs = now + rng.nextLong(1_400L, 3_600L)
            )
        }
    }

    internal fun stepWaves(dtSec: Float, nowMs: Long) {
        val safeDt = dtSec.coerceIn(0f, 0.08f)
        val lerpRate = (safeDt * 1.15f).coerceIn(0f, 1f)
        updateLayer(frontHarmonics, safeDt, lerpRate, nowMs, floatArrayOf(0.58f, 0.28f, 0.14f), floatArrayOf(1.05f, 1.58f, -0.82f))
        updateLayer(backHarmonics, safeDt, lerpRate, nowMs, floatArrayOf(0.54f, 0.30f, 0.16f), floatArrayOf(-0.78f, 1.32f, 1.85f))
        updateLayer(softHarmonics, safeDt, lerpRate, nowMs, floatArrayOf(0.60f, 0.26f, 0.14f), floatArrayOf(0.64f, -1.04f, 1.42f))
    }

    private fun updateLayer(
        layer: Array<WaveHarmonic>,
        dtSec: Float,
        lerpRate: Float,
        nowMs: Long,
        baseAmps: FloatArray,
        baseSpeeds: FloatArray
    ) {
        for (i in layer.indices) {
            val h = layer[i]
            if (nowMs >= h.nextRetargetMs) {
                h.targetAmplitude = baseAmps[i] * (0.52f + rng.nextFloat() * 0.85f)
                h.targetSpeed = baseSpeeds[i] * (0.62f + rng.nextFloat() * 0.86f)
                h.nextRetargetMs = nowMs + rng.nextLong(1_600L, 4_000L)
            }
            h.amplitude += (h.targetAmplitude - h.amplitude) * lerpRate
            h.speed += (h.targetSpeed - h.speed) * lerpRate
            h.phase += h.speed * dtSec
            if (h.phase > twoPi * 100f || h.phase < -twoPi * 100f) {
                h.phase %= twoPi
            }
        }
    }

    private fun sampleLayer(layer: Array<WaveHarmonic>, ratio: Float): Float {
        var sum = 0f
        for (i in layer.indices) {
            val h = layer[i]
            sum += h.amplitude * sin(twoPi * h.frequency * ratio - h.phase)
        }
        return sum
    }

    private fun startAnimationIfVisible() {
        if (animator?.isRunning == true) return
        if (!isAttachedToWindow || visibility != VISIBLE) return
        lastFrameMs = SystemClock.uptimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                val dtSec = (now - lastFrameMs) / 1000f
                lastFrameMs = now
                stepWaves(dtSec, now)
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimationIfVisible()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            startAnimationIfVisible()
        } else {
            stopAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val amplitude = (17f * density).coerceAtMost(h * 0.12f)
        val baseY = amplitude + (20f * density)
        val stepPx = maxOf(6f, w / 64f)

        drawWaveLayer(
            canvas = canvas,
            w = w,
            h = h,
            stepPx = stepPx,
            baseY = baseY - 8f * density,
            amplitude = amplitude * 0.88f,
            layer = softHarmonics,
            fillPath = softPath,
            fillPaint = softWavePaint,
            strokePath = null
        )

        drawWaveLayer(
            canvas = canvas,
            w = w,
            h = h,
            stepPx = stepPx,
            baseY = baseY - 4f * density,
            amplitude = amplitude * 0.82f,
            layer = backHarmonics,
            fillPath = backPath,
            fillPaint = backWavePaint,
            strokePath = null
        )

        drawWaveLayer(
            canvas = canvas,
            w = w,
            h = h,
            stepPx = stepPx,
            baseY = baseY,
            amplitude = amplitude,
            layer = frontHarmonics,
            fillPath = frontPath,
            fillPaint = frontWavePaint,
            strokePath = linePath
        )
    }

    private fun drawWaveLayer(
        canvas: Canvas,
        w: Float,
        h: Float,
        stepPx: Float,
        baseY: Float,
        amplitude: Float,
        layer: Array<WaveHarmonic>,
        fillPath: Path,
        fillPaint: Paint,
        strokePath: Path?
    ) {
        fillPath.reset()
        strokePath?.reset()
        fillPath.moveTo(0f, h)

        var x = 0f
        var first = true
        while (x <= w + stepPx) {
            val clampedX = x.coerceAtMost(w)
            val y = baseY + amplitude * sampleLayer(layer, clampedX / w)
            fillPath.lineTo(clampedX, y)
            if (strokePath != null) {
                if (first) {
                    strokePath.moveTo(clampedX, y)
                    first = false
                } else {
                    strokePath.lineTo(clampedX, y)
                }
            }
            x += stepPx
        }
        fillPath.lineTo(w, h)
        fillPath.close()
        canvas.drawPath(fillPath, fillPaint)
        if (strokePath != null) {
            canvas.drawPath(strokePath, waveLinePaint)
        }
    }
}
