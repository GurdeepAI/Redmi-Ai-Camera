package com.auravex.camera.camera

import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Handler
import android.view.Surface
import java.util.concurrent.Executor

/** Validates physical membership and routes one capture output to that physical camera. */
object PhysicalCaptureRouting {
    fun characteristics(manager: CameraManager, logicalCameraId: String, physicalCameraId: String?) =
        if (physicalCameraId == null) manager.getCameraCharacteristics(logicalCameraId) else {
            require(android.os.Build.VERSION.SDK_INT >= 28) { "Physical camera output requires Android 9 or newer" }
            val logical = manager.getCameraCharacteristics(logicalCameraId)
            require(physicalCameraId in logical.physicalCameraIds) {
                "Selected sensor is not a physical member of the selected logical camera"
            }
            manager.getCameraCharacteristics(physicalCameraId)
        }

    fun <T> setRequestKey(builder: CaptureRequest.Builder, key: CaptureRequest.Key<T>, value: T, physicalCameraId: String?) {
        if (physicalCameraId == null) builder.set(key, value) else builder.setPhysicalCameraKey(key, value, physicalCameraId)
    }

    fun createSession(
        device: CameraDevice,
        surface: Surface,
        physicalCameraId: String?,
        executor: Executor,
        handler: Handler,
        callback: CameraCaptureSession.StateCallback
    ) {
        if (physicalCameraId == null) {
            device.createCaptureSession(listOf(surface), callback, handler)
        } else {
            val output = OutputConfiguration(surface).apply { setPhysicalCameraId(physicalCameraId) }
            device.createCaptureSession(
                SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(output), executor, callback)
            )
        }
    }
}