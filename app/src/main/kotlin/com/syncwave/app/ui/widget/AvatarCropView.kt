package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max

/**
 * Interactive fixed-square (1:1) avatar crop editor with a 3x3 rule-of-thirds grid.
 * Regions outside the square crop box stay visible behind a semi-transparent scrim
 * during editing so users can position, zoom, rotate, and flip precisely before saving.
 */
class AvatarCropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 4f
        private const val CROP_AREA_RATIO = 0.72f
    }

    private var sourceBitmap: Bitmap? = null

    var rotationDeg: Int = 0
        private set
    var isFlippedHorizontal: Boolean = false
        private set
    var isFlippedVertical: Boolean = false
        private set
    var zoomScale: Float = MIN_ZOOM
        private set

    private var panX: Float = 0f
    private var panY: Float = 0f

    private val cropRect = RectF()
    private val drawMatrix = Matrix()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = Color.argb(168, 0, 0, 0) }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 255, 255, 255)
        strokeWidth = resources.displayMetrics.density * 1f
        style = Paint.Style.STROKE
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = resources.displayMetrics.density * 2f
        style = Paint.Style.STROKE
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = resources.displayMetrics.density * 3.5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    var onZoomChanged: ((Float) -> Unit)? = null

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                setZoom(zoomScale * detector.scaleFactor, notifyListener = true)
                return true
            }
        }
    )

    fun setImageBitmap(bitmap: Bitmap) {
        sourceBitmap = bitmap
        resetTransform()
    }

    fun getImageBitmap(): Bitmap? = sourceBitmap

    fun resetTransform() {
        rotationDeg = 0
        isFlippedHorizontal = false
        isFlippedVertical = false
        zoomScale = MIN_ZOOM
        panX = 0f
        panY = 0f
        onZoomChanged?.invoke(zoomScale)
        invalidate()
    }

    fun rotateLeft() {
        rotationDeg = (rotationDeg + 270) % 360
        // Swapping flip axes keeps screen-space Rotate + Flip order exact
        val tmp = isFlippedHorizontal
        isFlippedHorizontal = isFlippedVertical
        isFlippedVertical = tmp
        val oldPanX = panX
        panX = panY
        panY = -oldPanX
        clampPan()
        invalidate()
    }

    fun rotateRight() {
        rotationDeg = (rotationDeg + 90) % 360
        val tmp = isFlippedHorizontal
        isFlippedHorizontal = isFlippedVertical
        isFlippedVertical = tmp
        val oldPanX = panX
        panX = -panY
        panY = oldPanX
        clampPan()
        invalidate()
    }

    fun flipHorizontal() {
        isFlippedHorizontal = !isFlippedHorizontal
        panX = -panX
        clampPan()
        invalidate()
    }

    fun flipVertical() {
        isFlippedVertical = !isFlippedVertical
        panY = -panY
        clampPan()
        invalidate()
    }

    fun setZoom(scale: Float, notifyListener: Boolean = false) {
        zoomScale = scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        clampPan()
        if (notifyListener) onZoomChanged?.invoke(zoomScale)
        invalidate()
    }

    fun getCropRect(): RectF = RectF(cropRect)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = (minOf(w, h) * CROP_AREA_RATIO).coerceAtLeast(1f)
        val left = (w - side) / 2f
        val top = (h - side) / 2f
        cropRect.set(left, top, left + side, top + side)
        clampPan()
    }

    private fun effectiveDimensions(bmp: Bitmap): Pair<Float, Float> {
        return if (rotationDeg % 180 != 0) {
            bmp.height.toFloat() to bmp.width.toFloat()
        } else {
            bmp.width.toFloat() to bmp.height.toFloat()
        }
    }

    private fun clampPan() {
        val bmp = sourceBitmap ?: return
        val cropSize = cropRect.width()
        if (cropSize <= 0f) return
        val (effW, effH) = effectiveDimensions(bmp)
        if (effW <= 0f || effH <= 0f) return
        val totalScale = max(cropSize / effW, cropSize / effH) * zoomScale
        val maxPanX = max(0f, (effW * totalScale - cropSize) / 2f)
        val maxPanY = max(0f, (effH * totalScale - cropSize) / 2f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)
    }

    private fun buildCenteredMatrix(bmp: Bitmap, targetCropSize: Float, outMatrix: Matrix) {
        val (effW, effH) = effectiveDimensions(bmp)
        val baseScale = max(targetCropSize / effW, targetCropSize / effH)
        val totalScale = baseScale * zoomScale
        val scaleFactor = if (cropRect.width() > 0f) targetCropSize / cropRect.width() else 1f

        outMatrix.reset()
        // Center bitmap at origin
        outMatrix.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
        // Rotate first, then screen-space flip (swapped on +/-90° rotation)
        outMatrix.postRotate(rotationDeg.toFloat())
        outMatrix.postScale(
            if (isFlippedHorizontal) -1f else 1f,
            if (isFlippedVertical) -1f else 1f
        )
        outMatrix.postScale(totalScale, totalScale)
        outMatrix.postTranslate(panX * scaleFactor, panY * scaleFactor)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.parseColor("#181614"))

        val bmp = sourceBitmap ?: return
        if (cropRect.width() <= 0f) {
            onSizeChanged(width, height, width, height)
        }
        clampPan()

        buildCenteredMatrix(bmp, cropRect.width(), drawMatrix)
        drawMatrix.postTranslate(cropRect.centerX(), cropRect.centerY())
        canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)

        // Dim regions outside the fixed square crop frame while keeping them visible
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, cropRect.top, dimPaint)
        canvas.drawRect(0f, cropRect.bottom, w, h, dimPaint)
        canvas.drawRect(0f, cropRect.top, cropRect.left, cropRect.bottom, dimPaint)
        canvas.drawRect(cropRect.right, cropRect.top, w, cropRect.bottom, dimPaint)

        // 3x3 grid inside the fixed square crop frame
        val thirdW = cropRect.width() / 3f
        val thirdH = cropRect.height() / 3f
        for (i in 1..2) {
            val x = cropRect.left + thirdW * i
            val y = cropRect.top + thirdH * i
            canvas.drawLine(x, cropRect.top, x, cropRect.bottom, gridPaint)
            canvas.drawLine(cropRect.left, y, cropRect.right, y, gridPaint)
        }

        // Outer square frame border
        canvas.drawRect(cropRect, borderPaint)

        // Crisp corner bracket highlights
        val arm = minOf(cropRect.width() * 0.14f, resources.displayMetrics.density * 22f)
        val l = cropRect.left
        val t = cropRect.top
        val r = cropRect.right
        val b = cropRect.bottom
        canvas.drawLine(l, t, l + arm, t, cornerPaint)
        canvas.drawLine(l, t, l, t + arm, cornerPaint)
        canvas.drawLine(r - arm, t, r, t, cornerPaint)
        canvas.drawLine(r, t, r, t + arm, cornerPaint)
        canvas.drawLine(l, b, l + arm, b, cornerPaint)
        canvas.drawLine(l, b - arm, l, b, cornerPaint)
        canvas.drawLine(r - arm, b, r, b, cornerPaint)
        canvas.drawLine(r, b - arm, r, b, cornerPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sourceBitmap == null) return false
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && !scaleDetector.isInProgress && event.pointerCount == 1) {
                    panX += event.x - lastTouchX
                    panY += event.y - lastTouchY
                    clampPan()
                    invalidate()
                }
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    val remaining = if (event.actionIndex == 0) 1 else 0
                    lastTouchX = event.getX(remaining)
                    lastTouchY = event.getY(remaining)
                    isDragging = true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    internal fun computeExportMatrix(outputSize: Int = 512): Matrix? {
        val bmp = sourceBitmap ?: return null
        val size = outputSize.coerceAtLeast(64)
        clampPan()
        val exportMatrix = Matrix()
        buildCenteredMatrix(bmp, size.toFloat(), exportMatrix)
        exportMatrix.postTranslate(size / 2f, size / 2f)
        return exportMatrix
    }

    /**
     * Renders the exact visible region inside the 3x3 square crop frame into an outputSize x outputSize bitmap.
     */
    fun exportCroppedBitmap(outputSize: Int = 512): Bitmap? {
        val bmp = sourceBitmap ?: return null
        val size = outputSize.coerceAtLeast(64)
        val exportMatrix = computeExportMatrix(size) ?: return null

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(bmp, exportMatrix, bitmapPaint)
        return output
    }
}
