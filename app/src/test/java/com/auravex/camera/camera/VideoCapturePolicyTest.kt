package com.auravex.camera.camera

import android.hardware.camera2.CaptureRequest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCapturePolicyTest {
    @Test fun stabilizationRequiresDeviceSupportAndUserOptIn() {
        assertTrue(VideoCapturePolicy.stabilizationEnabled(
            true,
            intArrayOf(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
        ))
        assertFalse(VideoCapturePolicy.stabilizationEnabled(
            true,
            intArrayOf(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
        ))
        assertFalse(VideoCapturePolicy.stabilizationEnabled(false, intArrayOf(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)))
        assertFalse(VideoCapturePolicy.stabilizationEnabled(true, null))
    }

    @Test fun microphoneRequiresExplicitOptInAndRuntimePermission() {
        assertTrue(VideoCapturePolicy.audioEnabled(true, true))
        assertFalse(VideoCapturePolicy.audioEnabled(true, false))
        assertFalse(VideoCapturePolicy.audioEnabled(false, true))
        assertFalse(VideoCapturePolicy.audioEnabled(false, false))
    }
}
