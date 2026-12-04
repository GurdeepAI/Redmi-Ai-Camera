package com.auravex.camera.camera

/**
 * Keeps video controls honest when a device does not expose a requested Camera2 feature.
 */
object VideoCapturePolicy {
    fun stabilizationEnabled(requested: Boolean, availableModes: IntArray?): Boolean {
        if (!requested || availableModes == null) return false
        return availableModes.contains(android.hardware.camera2.CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
    }

    fun audioEnabled(requested: Boolean, permissionGranted: Boolean): Boolean =
        requested && permissionGranted
}
