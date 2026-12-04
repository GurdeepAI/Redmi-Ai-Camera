package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.media.Image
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
 * One-shot Camera2 RAW_SENSOR capture. CameraX must be unbound by the caller
 * before invoking this path and rebound from the completion callback.
 */
object RawDngCapture {
    private const val CAPTURE_TIMEOUT_MS = 20_000L

    fun capture(context: Context, cameraId: String, onComplete: (Result<Uri>) -> Unit, physicalCameraId: String? = null) {
        val appContext = context.applicationContext
        val thread = HandlerThread("AuravexRawCapture").apply { start() }
        val handler = Handler(thread.looper)
        val mainHandler = Handler(Looper.getMainLooper())
        val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val resolver = appContext.contentResolver

        var camera: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var reader: ImageReader? = null
        var characteristics: CameraCharacteristics? = null
        var captureResult: TotalCaptureResult? = null
        var rawImage: Image? = null
        val completed = AtomicBoolean(false)

        lateinit var timeout: Runnable
        fun finish(result: Result<Uri>) {
            if (!completed.compareAndSet(false, true)) return
            handler.removeCallbacks(timeout)
            runCatching { rawImage?.close() }
            rawImage = null
            runCatching { session?.close() }
            session = null
            runCatching { camera?.close() }
            camera = null
            runCatching { reader?.close() }
            reader = null
            thread.quitSafely()
            mainHandler.post { onComplete(result) }
        }

        timeout = Runnable {
            finish(Result.failure(IllegalStateException("RAW capture timed out; camera did not return a complete RAW frame")))
        }
        handler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)

        fun writeWhenReady() {
            if (completed.get()) return
            val image = rawImage ?: return
            val result = captureResult ?: return
            val cameraCharacteristics = characteristics ?: return
            rawImage = null
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "AURAVEX_RAW_$stamp.dng")
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AURAVEX")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create DNG media entry")
                try {
                    val output = resolver.openOutputStream(uri, "w")
                        ?: throw IllegalStateException("Could not open DNG output stream")
                    output.use { stream ->
                        val dngResult: CaptureResult = if (physicalCameraId == null) result else (result.physicalCameraResults[physicalCameraId]
                            ?: throw IllegalStateException("Selected physical sensor did not return DNG capture metadata"))
                        DngCreator(cameraCharacteristics, dngResult).use { creator ->
                            creator.writeImage(stream, image)
                        }
                    }
                    val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    check(resolver.update(uri, publish, null, null) > 0) {
                        "DNG was written but could not be published to the media library"
                    }
                    image.close()
                    finish(Result.success(uri))
                } catch (error: Throwable) {
                    resolver.delete(uri, null, null)
                    throw error
                }
            } catch (error: Throwable) {
                runCatching { image.close() }
                finish(Result.failure(error))
            }
        }

        try {
            val chars = PhysicalCaptureRouting.characteristics(manager, cameraId, physicalCameraId)
            characteristics = chars
            val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            require(capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)) {
                "Selected camera does not advertise RAW_SENSOR capture"
            }
            val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: throw IllegalStateException("Camera stream configuration is unavailable")
            val rawSize = streamMap.getOutputSizes(ImageFormat.RAW_SENSOR)
                ?.filter { it.width > 0 && it.height > 0 }
                ?.maxByOrNull { it.width.toLong() * it.height }
                ?: throw IllegalStateException("No RAW_SENSOR output size is advertised")
            reader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2)
            reader?.setOnImageAvailableListener({ source ->
                if (completed.get()) {
                    runCatching { source.acquireLatestImage()?.close() }
                    return@setOnImageAvailableListener
                }
                val next = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                rawImage?.close()
                rawImage = next
                writeWhenReady()
            }, handler)

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(opened: CameraDevice) {
                    if (completed.get()) {
                        opened.close()
                        return
                    }
                    camera = opened
                    val outputReader = reader ?: return finish(
                        Result.failure(IllegalStateException("RAW image reader was not created"))
                    )
                    try {
                        PhysicalCaptureRouting.createSession(
                            opened,
                            outputReader.surface,
                            physicalCameraId,
                            Executor { command -> handler.post(command) },
                            handler,
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(configured: CameraCaptureSession) {
                                    if (completed.get()) {
                                        configured.close()
                                        return
                                    }
                                    session = configured
                                    try {
                                        val request = opened.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                            addTarget(outputReader.surface)
                                            PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO, physicalCameraId)
                                            PhysicalCaptureRouting.setRequestKey(this, CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON, physicalCameraId)
                                        }.build()
                                        configured.capture(request, object : CameraCaptureSession.CaptureCallback() {
                                            override fun onCaptureCompleted(
                                                session: CameraCaptureSession,
                                                request: CaptureRequest,
                                                result: TotalCaptureResult
                                            ) {
                                                captureResult = result
                                                writeWhenReady()
                                            }

                                            override fun onCaptureFailed(
                                                session: CameraCaptureSession,
                                                request: CaptureRequest,
                                                failure: CaptureFailure
                                            ) {
                                                finish(Result.failure(IllegalStateException(
                                                    "Camera failed to capture RAW frame (reason ${failure.reason})"
                                                )))
                                            }
                                        }, handler)
                                    } catch (error: Throwable) {
                                        finish(Result.failure(error))
                                    }
                                }

                                override fun onConfigureFailed(failed: CameraCaptureSession) {
                                    finish(Result.failure(IllegalStateException("Camera rejected the RAW capture session")))
                                }
                            }
                        )
                    } catch (error: Throwable) {
                        finish(Result.failure(error))
                    }
                }

                override fun onDisconnected(disconnected: CameraDevice) {
                    disconnected.close()
                    finish(Result.failure(IllegalStateException("Camera disconnected during RAW capture")))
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
