package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Captures a JPEG from one physical member of a logical multi-camera.
 * Both the configured output and request target are tied to the selected physical ID;
 * this is not digital zoom or a CameraX logical-camera selection.
 */
object PhysicalCameraCapture {
    suspend fun capture(
        context: Context,
        logicalCameraId: String,
        physicalCameraId: String
    ): Uri = withTimeout(15_000L) {
        require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            "Physical camera output requires Android 9 or newer"
        }
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val logical = manager.getCameraCharacteristics(logicalCameraId)
        require(physicalCameraId in logical.physicalCameraIds) {
            "Selected sensor is not a physical member of this logical camera"
        }
        val physical = manager.getCameraCharacteristics(physicalCameraId)
        val displayRotation = (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager)
            .defaultDisplay.rotation
        val deviceDegrees = when (displayRotation) {
            android.view.Surface.ROTATION_90 -> 90
            android.view.Surface.ROTATION_180 -> 180
            android.view.Surface.ROTATION_270 -> 270
            else -> 0
        }
        val sensorOrientation = physical.get(android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val isFront = physical.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
            android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
        val jpegOrientation = PhysicalCameraOrientation.jpegOrientation(
            sensorOrientation, deviceDegrees, isFront
        )
        val map = physical.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSizes = map?.getOutputSizes(android.graphics.ImageFormat.JPEG)
            ?.map { PhysicalCameraCapturePolicy.PixelSize(it.width, it.height) }
            ?: emptyList()
        val selectedSize = PhysicalCameraCapturePolicy.chooseJpegSize(jpegSizes)
        val jpegSize = android.util.Size(selectedSize.width, selectedSize.height)
        val reader = ImageReader.newInstance(jpegSize.width, jpegSize.height, android.graphics.ImageFormat.JPEG, 2)
        val thread = HandlerThread("AuravexPhysicalCapture").apply { start() }
        val handler = Handler(thread.looper)
        val executor: Executor = Executor { command -> handler.post(command) }
        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var outputUri: Uri? = null
        try {
            suspendCancellableCoroutine { continuation ->
                val finished = AtomicBoolean(false)
                fun fail(error: Throwable) {
                    if (finished.compareAndSet(false, true)) {
                        continuation.resumeWithException(error)
                    }
                }
                continuation.invokeOnCancellation {
                    finished.set(true)
                    runCatching { session?.close() }
                    runCatching { device?.close() }
                }
                reader.setOnImageAvailableListener({ source ->
                    val image = runCatching { source.acquireNextImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    val bytes = try {
                        val buffer = image.planes[0].buffer
                        ByteArray(buffer.remaining()).also(buffer::get)
                    } finally {
                        image.close()
                    }
                    if (!finished.get()) {
                        runCatching {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME,
                                    "AURAVEX_PHYSICAL_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AURAVEX")
                            }
                            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                                ?: error("Unable to create output photo")
                            outputUri = uri
                            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                                ?: error("Unable to write output photo")
                            if (finished.compareAndSet(false, true)) continuation.resume(uri)
                            else context.contentResolver.delete(uri, null, null)
                        }.onFailure(::fail)
                    }
                }, handler)

                try {
                    manager.openCamera(logicalCameraId, executor, object : CameraDevice.StateCallback() {
                        override fun onOpened(opened: CameraDevice) {
                            device = opened
                            try {
                                val output = OutputConfiguration(reader.surface).apply {
                                    setPhysicalCameraId(physicalCameraId)
                                }
                                val config = SessionConfiguration(
                                    SessionConfiguration.SESSION_REGULAR,
                                    listOf(output),
                                    executor,
                                    object : CameraCaptureSession.StateCallback() {
                                        override fun onConfigured(configured: CameraCaptureSession) {
                                            session = configured
                                            try {
                                                val request = opened.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                    addTarget(reader.surface)
                                                    set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                                    set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation)
                                                }.build()
                                                configured.capture(request, object : CameraCaptureSession.CaptureCallback() {
                                                    override fun onCaptureFailed(
                                                        session: CameraCaptureSession,
                                                        request: CaptureRequest,
                                                        failure: android.hardware.camera2.CaptureFailure
                                                    ) {
                                                        fail(IllegalStateException("Physical sensor capture failed: ${failure.reason}"))
                                                    }
                                                }, handler)
                                            } catch (error: Throwable) { fail(error) }
                                        }
                                        override fun onConfigureFailed(configured: CameraCaptureSession) {
                                            fail(IllegalStateException("Device rejected physical sensor output configuration"))
                                        }
                                    }
                                )
                                opened.createCaptureSession(config)
                            } catch (error: Throwable) { fail(error) }
                        }
                        override fun onDisconnected(disconnected: CameraDevice) {
                            disconnected.close()
                            fail(IllegalStateException("Physical camera disconnected"))
                        }
                        override fun onError(failed: CameraDevice, error: Int) {
                            failed.close()
                            fail(IllegalStateException("Camera2 open failed: $error"))
                        }
                    })
                } catch (error: Throwable) { fail(error) }
            }
        } catch (error: Throwable) {
            outputUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            throw error
        } finally {
            runCatching { session?.close() }
            runCatching { device?.close() }
            runCatching { reader.close() }
            thread.quitSafely()
        }
    }
}
