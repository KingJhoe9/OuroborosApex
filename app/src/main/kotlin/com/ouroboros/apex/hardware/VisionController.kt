package com.ouroboros.apex.hardware

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  VISION CONTROLLER — Camera2 + OCR Frame Analysis       ║
 * ║  Torch control, zoom, 1fps frame capture, ML Kit OCR.   ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class VisionController(private val context: Context) {

    companion object {
        private const val TAG = "VisionController"
        private const val CAPTURE_WIDTH = 1280
        private const val CAPTURE_HEIGHT = 720
    }

    private var cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private val cameraThread = HandlerThread("VisionThread").also { it.start() }
    private val cameraHandler = Handler(cameraThread.looper)

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    var onFrameText: ((text: String, bitmap: Bitmap) -> Unit)? = null
    var onTorchChanged: ((on: Boolean) -> Unit)? = null

    private var torchOn = false
    private var currentCameraId: String? = null

    fun init() {
        currentCameraId = getBackCamera()
        Log.i(TAG, "VisionController ready. Camera: $currentCameraId")
    }

    fun openCamera(onOpened: () -> Unit) {
        if (!hasPermission()) {
            Log.e(TAG, "CAMERA permission not granted.")
            return
        }
        val cameraId = currentCameraId ?: return

        cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                cameraDevice = camera
                setupImageCapture()
                onOpened()
                Log.i(TAG, "Camera opened.")
            }
            override fun onDisconnected(camera: CameraDevice) {
                camera.close(); cameraDevice = null
            }
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close(); cameraDevice = null
                Log.e(TAG, "Camera error: $error")
            }
        }, cameraHandler)
    }

    fun closeCamera() {
        captureSession?.close()
        cameraDevice?.close()
        imageReader?.close()
        captureSession = null
        cameraDevice = null
        imageReader = null
    }

    fun setTorch(on: Boolean) {
        val cameraId = currentCameraId ?: return
        try {
            cameraManager.setTorchMode(cameraId, on)
            torchOn = on
            onTorchChanged?.invoke(on)
            Log.d(TAG, "Torch: ${if (on) "ON" else "OFF"}")
        } catch (e: Exception) {
            Log.e(TAG, "Torch error: ${e.message}")
        }
    }

    fun toggleTorch() = setTorch(!torchOn)

    fun setZoom(zoomRatio: Float) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        try {
            val characteristics = cameraManager.getCameraCharacteristics(device.id)
            val maxZoom = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
            val clampedZoom = zoomRatio.coerceIn(1f, maxZoom)

            val sensorSize = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)!!
            val cropW = (sensorSize.width() / clampedZoom).toInt()
            val cropH = (sensorSize.height() / clampedZoom).toInt()
            val cropX = (sensorSize.width() - cropW) / 2
            val cropY = (sensorSize.height() - cropH) / 2
            val cropRegion = android.graphics.Rect(cropX, cropY, cropX + cropW, cropY + cropH)

            val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            imageReader?.surface?.let { requestBuilder.addTarget(it) }
            requestBuilder.set(CaptureRequest.SCALER_CROP_REGION, cropRegion)

            session.setRepeatingRequest(requestBuilder.build(), null, cameraHandler)
            Log.d(TAG, "Zoom set to ${clampedZoom}x")
        } catch (e: Exception) {
            Log.e(TAG, "Zoom error: ${e.message}")
        }
    }

    /** Capture a single frame and run OCR on it */
    suspend fun captureAndRecognize(): String = suspendCancellableCoroutine { cont ->
        val reader = imageReader ?: run { cont.resume("[no camera]"); return@suspendCancellableCoroutine }

        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val planes = image.planes
                val buffer = planes[0].buffer
                val pixelStride = planes[0].pixelStride
                val rowStride = planes[0].rowStride
                val rowPadding = rowStride - pixelStride * CAPTURE_WIDTH
                val bmp = Bitmap.createBitmap(
                    CAPTURE_WIDTH + rowPadding / pixelStride, CAPTURE_HEIGHT, Bitmap.Config.ARGB_8888
                )
                bmp.copyPixelsFromBuffer(buffer)

                val inputImage = InputImage.fromBitmap(bmp, 0)
                textRecognizer.process(inputImage)
                    .addOnSuccessListener { result ->
                        val text = result.text
                        onFrameText?.invoke(text, bmp)
                        if (cont.isActive) cont.resume(text)
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resume("[OCR error: ${e.message}]")
                    }
            } finally {
                image.close()
            }
        }, cameraHandler)
    }

    private fun setupImageCapture() {
        val device = cameraDevice ?: return
        imageReader = ImageReader.newInstance(
            CAPTURE_WIDTH, CAPTURE_HEIGHT, android.graphics.ImageFormat.YUV_420_888, 2
        )

        val surfaces = listOf(imageReader!!.surface)
        device.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                captureSession = session
                val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(imageReader!!.surface)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
                session.setRepeatingRequest(request.build(), null, cameraHandler)
                Log.i(TAG, "Capture session configured.")
            }
            override fun onConfigureFailed(session: CameraCaptureSession) {
                Log.e(TAG, "Capture session config failed.")
            }
        }, cameraHandler)
    }

    private fun getBackCamera(): String? {
        return cameraManager.cameraIdList.find { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun shutdown() {
        closeCamera()
        cameraThread.quitSafely()
        textRecognizer.close()
    }
}
