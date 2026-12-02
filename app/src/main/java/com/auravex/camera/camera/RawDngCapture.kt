package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.DngCreator
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore

/**
 * One-shot Camera2 RAW_SENSOR capture. CameraX must be unbound by the caller
 * before invoking this path and rebound from the completion callback.
 */
object RawDngCapture {
    fun capture(context: Context, cameraId: String, onComplete: (Result<Uri>) -> Unit) {
        val thread = HandlerThread("AuravexRawCapture").apply { start() }
        val handler = Handler(thread.looper)
        val mainHandler = Handler(Looper.getMainLooper())
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val resolver = context.contentResolver

        var camera: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var reader: ImageReader? = null
        var characteristics: CameraCharacteristics? = null
        var captureResult: TotalCaptureResult? = null
        var rawImage: Image? = null
        var completed = false

        fun finish(result: Result<Uri>) {
            if (completed) return
            completed = true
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

        fun writeWhenReady() {
            val image = rawImage ?: return
            val result = captureResult ?: return
            val cameraCharacteristics = characteristics ?: return
            rawImage = null
            try {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", java.util.Locale.US)
                    .format(java.util.Date())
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
                        DngCreator(cameraCharacteristics, result).use { creator ->
                            creator.writeImage(stream, image)
                        }
                    }
                    val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, publish, null, null)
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
            val chars = manager.getCameraCharacteristics(cameraId)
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
                if (completed) {
                    source.acquireNextImage()?.close()
                    return@setOnImageAvailableListener
                }
                val next = source.acquireNextImage() ?: return@setOnImageAvailableListener
                rawImage?.close()
                rawImage = next
                writeWhenReady()
            }, handler)

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(opened: CameraDevice) {
                    if (completed) {
                        opened.close()
                        return
                    }
                    camera = opened
                    val outputReader = reader ?: return finish(Result.failure(
                        IllegalStateException("RAW image reader was not created")
                    ))
                    try {
                        opened.createCaptureSession(
                            listOf(outputReader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(configured: CameraCaptureSession) {
                                    if (completed) {
                                        configured.close()
                                        return
                                    }
                                    session = configured
                                    try {
                                        val request = opened.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                            addTarget(outputReader.surface)
                                            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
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
                                        }, handler)
                                    } catch (error: Throwable) {
                                        finish(Result.failure(error))
                                    }
                                }

                                override fun onConfigureFailed(failed: CameraCaptureSession) {
                                    finish(Result.failure(IllegalStateException("Camera rejected the RAW capture session")))
                                }
                            },
                            handler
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
