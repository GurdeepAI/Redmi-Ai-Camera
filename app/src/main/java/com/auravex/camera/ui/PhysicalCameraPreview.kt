package com.auravex.camera.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.auravex.camera.camera.PhysicalCameraPreviewPolicy
import java.util.concurrent.Executor

/**
 * Dedicated Camera2 preview routed to one physical member of a logical camera.
 * CameraX must be unbound by the caller while this view is active.
 */
@Composable
fun PhysicalCameraPreview(
    logicalCameraId: String,
    physicalCameraId: String,
    modifier: Modifier = Modifier,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnError = rememberUpdatedState(onError)
    val textureView = remember { TextureView(context) }
    var lifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> lifecycleStarted = true
                Lifecycle.Event.ON_STOP -> lifecycleStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(logicalCameraId, physicalCameraId, textureView, lifecycleStarted) {
        if (!lifecycleStarted) {
            onDispose { }
        } else {
        val thread = HandlerThread("AuravexPhysicalPreview").apply { start() }
        val handler = Handler(thread.looper)
        val executor = Executor { command -> handler.post(command); Unit }
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        var camera: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var previewSurface: Surface? = null
        var stopped = false

        fun reportError(message: String) {
            textureView.post {
                if (!stopped) latestOnError.value(message)
            }
        }

        fun closeCameraResources() {
            runCatching { session?.stopRepeating() }
            runCatching { session?.abortCaptures() }
            runCatching { session?.close() }
            session = null
            runCatching { camera?.close() }
            camera = null
            runCatching { previewSurface?.release() }
            previewSurface = null
        }

        fun startCamera(surfaceTexture: SurfaceTexture) {
            if (stopped || camera != null) return
            if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                reportError("Camera permission is required for physical preview")
                return
            }
            try {
                val logical = manager.getCameraCharacteristics(logicalCameraId)
                require(physicalCameraId in logical.physicalCameraIds) {
                    "Selected sensor is not part of the chosen logical camera"
                }
                val physical = manager.getCameraCharacteristics(physicalCameraId)
                val map = physical.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    ?: error("Physical sensor does not expose a preview stream map")
                val advertised = map.getOutputSizes(SurfaceTexture::class.java)
                    ?: error("Physical sensor does not advertise SurfaceTexture preview sizes")
                val size = PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(
                    advertised.map { PhysicalCameraPreviewPolicy.PreviewSize(it.width, it.height) }
                )
                surfaceTexture.setDefaultBufferSize(size.width, size.height)
                val outputSurface = Surface(surfaceTexture)
                previewSurface = outputSurface

                manager.openCamera(logicalCameraId, executor, object : CameraDevice.StateCallback() {
                    override fun onOpened(opened: CameraDevice) {
                        if (stopped) {
                            opened.close()
                            return
                        }
                        camera = opened
                        try {
                            val output = OutputConfiguration(outputSurface).apply {
                                setPhysicalCameraId(physicalCameraId)
                            }
                            val configuration = SessionConfiguration(
                                SessionConfiguration.SESSION_REGULAR,
                                listOf(output),
                                executor,
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(configured: CameraCaptureSession) {
                                        if (stopped) {
                                            configured.close()
                                            return
                                        }
                                        session = configured
                                        try {
                                            val afModes = physical.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                                                ?.toSet().orEmpty()
                                            val afMode = when {
                                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE in afModes ->
                                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                                CaptureRequest.CONTROL_AF_MODE_AUTO in afModes ->
                                                    CaptureRequest.CONTROL_AF_MODE_AUTO
                                                else -> CaptureRequest.CONTROL_AF_MODE_OFF
                                            }
                                            val request = opened.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                                addTarget(outputSurface)
                                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                                set(CaptureRequest.CONTROL_AF_MODE, afMode)
                                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                            }.build()
                                            configured.setRepeatingRequest(request, null, handler)
                                        } catch (error: Throwable) {
                                            reportError("Physical preview request failed: " + (error.message ?: "camera error"))
                                            closeCameraResources()
                                        }
                                    }

                                    override fun onConfigureFailed(failed: CameraCaptureSession) {
                                        failed.close()
                                        reportError("This device rejected the physical-sensor preview stream")
                                        closeCameraResources()
                                    }
                                }
                            )
                            opened.createCaptureSession(configuration)
                        } catch (error: Throwable) {
                            reportError("Could not configure physical preview: " + (error.message ?: "camera error"))
                            closeCameraResources()
                        }
                    }

                    override fun onDisconnected(disconnected: CameraDevice) {
                        disconnected.close()
                        if (camera === disconnected) camera = null
                        reportError("Physical camera disconnected")
                    }

                    override fun onError(failed: CameraDevice, error: Int) {
                        failed.close()
                        if (camera === failed) camera = null
                        reportError("Physical camera could not open (Camera2 error $error)")
                    }
                })
            } catch (error: Throwable) {
                closeCameraResources()
                reportError(error.message ?: "Physical preview is unavailable")
            }
        }

        val listener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                startCamera(surface)
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                closeCameraResources()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        textureView.surfaceTextureListener = listener
        if (textureView.isAvailable) {
            textureView.surfaceTexture?.let(::startCamera)
        }

        onDispose {
            stopped = true
            textureView.surfaceTextureListener = null
            closeCameraResources()
            thread.quitSafely()
        }
        }
    }

    AndroidView(
        factory = { textureView },
        modifier = modifier,
        update = { }
    )
}
