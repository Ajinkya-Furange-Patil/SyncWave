package com.syncwave.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.syncwave.app.databinding.ActivityQrScannerBinding
import com.syncwave.app.mesh.RoomQrCodec
import java.util.concurrent.atomic.AtomicBoolean

class QrScannerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_QR_PAYLOAD = "extra_qr_payload"
    }

    private lateinit var binding: ActivityQrScannerBinding
    private val qrReader = QRCodeReader()
    private val decodeHints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
    )
    private val foundResult = AtomicBoolean(false)
    private val decoding = AtomicBoolean(false)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSize = Size(1280, 720)
    private var frameCounter = 0

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            tryStartPreview()
        } else {
            Toast.makeText(this, "Camera permission is required to scan QR code", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityQrScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnCloseQrScanner.setOnClickListener { finish() }

        binding.tvCameraPreview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                tryStartPreview()
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
    }

    override fun onResume() {
        super.onResume()
        startBackgroundThread()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            tryStartPreview()
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onPause() {
        closeCamera()
        stopBackgroundThread()
        super.onPause()
    }

    private fun startBackgroundThread() {
        if (cameraThread != null) return
        cameraThread = HandlerThread("SyncWaveQrCam").apply { start() }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    private fun stopBackgroundThread() {
        cameraThread?.quitSafely()
        runCatching { cameraThread?.join(500) }
        cameraThread = null
        cameraHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun tryStartPreview() {
        if (!binding.tvCameraPreview.isAvailable) return
        if (cameraDevice != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val mgr = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val cameraId = mgr.cameraIdList.firstOrNull { id ->
            val chars = mgr.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: mgr.cameraIdList.firstOrNull() ?: return

        val chars = mgr.getCameraCharacteristics(cameraId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val yuvSizes = map?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        previewSize = yuvSizes
            .filter { it.width in 640..1280 && it.height in 480..960 }
            .maxByOrNull { it.width * it.height }
            ?: yuvSizes.firstOrNull()
            ?: Size(640, 480)

        configureTextureTransform(binding.tvCameraPreview.width, binding.tvCameraPreview.height)

        imageReader = ImageReader.newInstance(previewSize.width, previewSize.height, ImageFormat.YUV_420_888, 2).apply {
            setOnImageAvailableListener({ reader ->
                val img = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                if (foundResult.get() || !decoding.compareAndSet(false, true)) {
                    img.close()
                    return@setOnImageAvailableListener
                }
                try {
                    val plane = img.planes[0]
                    val w = img.width
                    val h = img.height
                    val rowStride = plane.rowStride
                    val buf = plane.buffer
                    val yBytes = ByteArray(w * h)
                    if (rowStride == w) {
                        buf.get(yBytes)
                    } else {
                        for (row in 0 until h) {
                            buf.position(row * rowStride)
                            buf.get(yBytes, row * w, w)
                        }
                    }

                    // Cycle through 0, 90, 180, 270 degree orientations so any phone holds work cleanly
                    val rot = (frameCounter++ % 4) * 90
                    val decodedText = decodeLuminance(yBytes, w, h, rot)
                    if (decodedText != null && RoomQrCodec.parse(decodedText) != null) {
                        if (foundResult.compareAndSet(false, true)) {
                            runOnUiThread {
                                setResult(RESULT_OK, Intent().putExtra(EXTRA_QR_PAYLOAD, decodedText))
                                finish()
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    img.close()
                    decoding.set(false)
                }
            }, cameraHandler)
        }

        runCatching {
            mgr.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createCameraSession(camera)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                }
            }, cameraHandler)
        }.onFailure {
            Toast.makeText(this, "Unable to open camera", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun createCameraSession(camera: CameraDevice) {
        val texture = binding.tvCameraPreview.surfaceTexture ?: return
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(texture)
        val readerSurface = imageReader?.surface ?: return

        @Suppress("DEPRECATION")
        camera.createCaptureSession(
            listOf(previewSurface, readerSurface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null) return
                    captureSession = session
                    val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(previewSurface)
                        addTarget(readerSurface)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }.build()
                    runCatching { session.setRepeatingRequest(req, null, cameraHandler) }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) = Unit
            },
            cameraHandler
        )
    }

    private fun configureTextureTransform(viewW: Int, viewH: Int) {
        if (viewW == 0 || viewH == 0) return
        val matrix = Matrix()
        val cx = viewW / 2f
        val cy = viewH / 2f
        val scaleX = previewSize.height.toFloat() / viewW.toFloat()
        val scaleY = previewSize.width.toFloat() / viewH.toFloat()
        val scale = maxOf(scaleX, scaleY)
        matrix.setScale(scale / scaleX, scale / scaleY, cx, cy)
        binding.tvCameraPreview.setTransform(matrix)
    }

    private fun decodeLuminance(yBytes: ByteArray, w: Int, h: Int, rotationDeg: Int): String? {
        val data: ByteArray
        val lw: Int
        val lh: Int
        when (rotationDeg) {
            90 -> {
                data = ByteArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        data[x * h + (h - 1 - y)] = yBytes[y * w + x]
                    }
                }
                lw = h
                lh = w
            }
            180 -> {
                data = ByteArray(w * h)
                val last = w * h - 1
                for (i in 0 until w * h) {
                    data[last - i] = yBytes[i]
                }
                lw = w
                lh = h
            }
            270 -> {
                data = ByteArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        data[(w - 1 - x) * h + y] = yBytes[y * w + x]
                    }
                }
                lw = h
                lh = w
            }
            else -> {
                data = yBytes
                lw = w
                lh = h
            }
        }
        val source = PlanarYUVLuminanceSource(data, lw, lh, 0, 0, lw, lh, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return try {
            qrReader.decode(bitmap, decodeHints).text
        } catch (_: Exception) {
            qrReader.reset()
            null
        }
    }

    private fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
    }
}
