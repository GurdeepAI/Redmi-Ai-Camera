package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executor

/**
 * Camera2 three-frame AE bracket and bounded-resolution exposure fusion.
 * CameraX must be unbound by the caller and rebound from onComplete.
 */
object HdrCapture {
    private const val TIMEOUT_MS = 25_000L
    private const val MAX_OUTPUT_PIXELS = 6_000_000L

    fun capture(
        context: Context,
        cameraId: String,
        compensationIndices: List<Int>,
        onComplete: (Result<Uri>) -> Unit,
        physicalCameraId: String? = null
    ) {
        val app = context.applicationContext
        val worker = HandlerThread("AuravexHdrCapture").apply { start() }
        val handler = Handler(worker.looper)
        val main = Handler(Looper.getMainLooper())
        val manager = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val resolver = app.contentResolver
        val completed = AtomicBoolean(false)
        val frames = mutableListOf<ByteArray>()
        var camera: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var reader: ImageReader? = null
        var frameIndex = 0
        var pendingBytes: ByteArray? = null
        var pendingResult = false
        lateinit var timeout: Runnable
        lateinit var captureNext: (CameraCaptureSession, CameraDevice) -> Unit

        fun finish(result: Result<Uri>) {
            if (!completed.compareAndSet(false, true)) return
            handler.removeCallbacks(timeout)
            runCatching { session?.close() }
            runCatching { camera?.close() }
            runCatching { reader?.close() }
            session = null
            camera = null
            reader = null
            worker.quitSafely()
            main.post { onComplete(result) }
        }

        timeout = Runnable {
            finish(Result.failure(IllegalStateException("HDR capture timed out before all bracket frames arrived")))
        }
        handler.postDelayed(timeout, TIMEOUT_MS)

        fun saveFusedJpeg() {
            try {
                check(frames.size == 3) { "HDR requires exactly three source frames" }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(frames[1], 0, frames[1].size, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Camera returned an invalid JPEG" }
                var sample = 1
                while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > MAX_OUTPUT_PIXELS) {
                    sample *= 2
                }
                fun decode(bytes: ByteArray): Bitmap =
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }) ?: throw IllegalStateException("Could not decode HDR source frame")

                val bitmaps = frames.map(::decode)
                try {
                    val width = bitmaps[0].width
                    val height = bitmaps[0].height
                    require(bitmaps.all { it.width == width && it.height == height }) {
                        "Bracket frames have inconsistent dimensions"
                    }
                    val merged = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    // Process one scanline at a time to avoid three full-size pixel arrays.
                    val underRow = IntArray(width)
                    val baseRow = IntArray(width)
                    val overRow = IntArray(width)
                    val outputRow = IntArray(width)
                    try {
                        for (y in 0 until height) {
                            bitmaps[0].getPixels(underRow, 0, width, 0, y, width, 1)
                            bitmaps[1].getPixels(baseRow, 0, width, 0, y, width, 1)
                            bitmaps[2].getPixels(overRow, 0, width, 0, y, width, 1)
                            HdrFusionMath.fuseInto(underRow, baseRow, overRow, outputRow)
                            merged.setPixels(outputRow, 0, width, 0, y, width, 1)
                        }
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, "AURAVEX_HDR_$stamp.jpg")
                            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AURAVEX")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("Could not create HDR media entry")
                        try {
                            val output = resolver.openOutputStream(uri, "w")
                                ?: throw IllegalStateException("Could not open HDR output stream")
                            output.use {
                                check(merged.compress(Bitmap.CompressFormat.JPEG, 94, it)) {
                                    "Could not encode fused HDR JPEG"
                                }
                            }
                            val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                            check(resolver.update(uri, publish, null, null) > 0) {
                                "HDR JPEG was written but could not be published"
                            }
                            finish(Result.success(uri))
                        } catch (error: Throwable) {
                            resolver.delete(uri, null, null)
                            throw error
                        }
                    } finally {
                        merged.recycle()
                    }
                } finally {
                    bitmaps.forEach { runCatching { it.recycle() } }
                }
            } catch (error: Throwable) {
                finish(Result.failure(error))
            }
        }

        fun pairReady(active: CameraCaptureSession, device: CameraDevice) {
            if (completed.get() || !pendingResult || pendingBytes == null) return
            frames += pendingBytes!!
            pendingBytes = null
            pendingResult = false
            frameIndex++
            if (frameIndex == 3) saveFusedJpeg() else captureNext(active, device)
        }

        captureNext = next@{ active, device ->
            if (completed.get()) return@next
            val index = frameIndex
            val compensation = compensationIndices[index]
            pendingBytes = null
            pendingResult = false
            try {
                val request = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(reader!!.surface)
                    PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO, physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON, physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, compensation, physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_AE_LOCK, false, physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE, physicalCameraId)
                    set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                }.build()
                active.capture(request, object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: android.hardware.camera2.TotalCaptureResult
                    ) {
                        pendingResult = true
                        pairReady(active, device)
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        finish(Result.failure(IllegalStateException(
                            "HDR frame ${index + 1} failed (reason ${failure.reason})"
                        )))
                    }
                }, handler)
            } catch (error: Throwable) {
                finish(Result.failure(error))
            }
        }

        try {
            val characteristics = PhysicalCaptureRouting.characteristics(manager, cameraId, physicalCameraId)
            val range = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                ?: throw IllegalStateException("Selected camera does not expose AE compensation")
            require(compensationIndices.size == 3 && compensationIndices.distinct().size == 3) {
                "HDR requires three distinct exposure steps"
            }
            require(compensationIndices.all { it in range }) { "HDR bracket exceeds camera capability" }
            val streamMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: throw IllegalStateException("Camera output configuration is unavailable")
            val jpegSize = streamMap.getOutputSizes(ImageFormat.JPEG)
                ?.filter { it.width > 0 && it.height > 0 }
                ?.let { sizes ->
                    sizes.filter { it.width.toLong() * it.height <= 16_000_000L }
                        .maxByOrNull { it.width.toLong() * it.height }
                        ?: sizes.minByOrNull { it.width.toLong() * it.height }
                } ?: throw IllegalStateException("Selected camera does not advertise JPEG output")
            reader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2)
            reader!!.setOnImageAvailableListener({ source ->
                if (completed.get()) {
                    runCatching { source.acquireNextImage()?.close() }
                    return@setOnImageAvailableListener
                }
                val image = runCatching { source.acquireNextImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    pendingBytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    val active = session
                    val device = camera
                    if (active != null && device != null) pairReady(active, device)
                } catch (error: Throwable) {
                    finish(Result.failure(error))
                } finally {
                    image.close()
                }
            }, handler)

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(opened: CameraDevice) {
                    if (completed.get()) {
                        opened.close()
                        return
                    }
                    camera = opened
                    val outputReader = reader ?: return finish(Result.failure(IllegalStateException("HDR reader unavailable")))
                    try {
                        PhysicalCaptureRouting.createSession(opened, outputReader.surface, physicalCameraId, Executor { command -> handler.post(command) }, handler, object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(configured: CameraCaptureSession) {
                                if (completed.get()) {
                                    configured.close()
                                    return
                                }
                                session = configured
                                captureNext(configured, opened)
                            }

                            override fun onConfigureFailed(failed: CameraCaptureSession) {
                                finish(Result.failure(IllegalStateException("Camera rejected the HDR capture session")))
                            }
                        })
                    } catch (error: Throwable) {
                        finish(Result.failure(error))
                    }
                }

                override fun onDisconnected(disconnected: CameraDevice) {
                    disconnected.close()
                    finish(Result.failure(IllegalStateException("Camera disconnected during HDR capture")))
                }

                override fun onError(failed: CameraDevice, error: Int) {
                    failed.close()
                    finish(Result.failure(IllegalStateException("Camera2 open failed with error $error")))
                }
            }, handler)
        } catch (error: Throwable) {
            finish(Result.failure(error))
        }
    }
}
