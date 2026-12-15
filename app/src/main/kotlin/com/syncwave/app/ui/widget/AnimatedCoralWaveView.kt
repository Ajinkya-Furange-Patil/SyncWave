package com.syncwave.app.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.syncwave.app.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * Draws a smooth layered coral wave whose crests glide continuously from left to right.
 */
class AnimatedCoralWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val backWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55EB5A47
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

    private val backPath = Path()
    private val frontPath = Path()
    private val linePath = Path()

    private var phaseRad = 0f
    private var animator: ValueAnimator? = null

    private fun startAnimationIfVisible() {
        if (animator?.isRunning == true) return
        if (!isAttachedToWindow || visibility != VISIBLE) return
        animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 4200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phaseRad = anim.animatedValue as Float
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

        val amplitude = (16f * density).coerceAtMost(h * 0.12f)
        val baseY = amplitude + (12f * density)
        val stepPx = maxOf(6f, w / 64f)
        val twoPi = (2.0 * PI).toFloat()

        // Secondary soft shadow wave slightly offset and drifting left-to-right
        backPath.reset()
        backPath.moveTo(0f, h)
        var x = 0f
        while (x <= w + stepPx) {
            val clampedX = x.coerceAtMost(w)
            val ratio = clampedX / w
            val y = (baseY - 4f * density) +
                (amplitude * 0.72f) * sin(twoPi * 1.5f * ratio - phaseRad + 1.1f)
            backPath.lineTo(clampedX, y)
            x += stepPx
        }
        backPath.lineTo(w, h)
        backPath.close()
        canvas.drawPath(backPath, backWavePaint)

        // Primary solid coral wave + visible moving wave line (left -> right via `- phaseRad`)
        frontPath.reset()
        linePath.reset()
        frontPath.moveTo(0f, h)
        x = 0f
        var firstPoint = true
        while (x <= w + stepPx) {
            val clampedX = x.coerceAtMost(w)
            val ratio = clampedX / w
            val y = baseY + amplitude * sin(twoPi * 2.0f * ratio - phaseRad)
            frontPath.lineTo(clampedX, y)
            if (firstPoint) {
                linePath.moveTo(clampedX, y)
                firstPoint = false
            } else {
                linePath.lineTo(clampedX, y)
            }
            x += stepPx
        }
        frontPath.lineTo(w, h)
        frontPath.close()
        canvas.drawPath(frontPath, frontWavePaint)
        canvas.drawPath(linePath, waveLinePaint)
    }
}
