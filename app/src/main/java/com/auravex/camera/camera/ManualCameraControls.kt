package com.auravex.camera.camera

import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.RggbChannelVector
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.view.LifecycleCameraController

/**
 * Applies manual values to CameraX's repeating Camera2 request.
 * The caller must check the device's advertised manual-sensor capability.
 */
object ManualCameraControls {
    fun apply(
        controller: LifecycleCameraController,
        iso: Int,
        exposureTimeNs: Long,
        whiteBalanceKelvin: Int,
        manualExposure: Boolean
    ): Boolean = runCatching {
        val cameraControl = controller.cameraControl ?: return false
        val camera2Control = Camera2CameraControl.from(cameraControl)
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                if (manualExposure) CaptureRequest.CONTROL_AE_MODE_OFF
                else CaptureRequest.CONTROL_AE_MODE_ON
            )

        if (manualExposure) {
            options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.coerceIn(50, 6400))
            options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureTimeNs.coerceIn(100_000L, 1_000_000_000L))
        }

        val gains = gainsForKelvin(whiteBalanceKelvin)
        options.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
        options.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
        options.setCaptureRequestOption(
            CaptureRequest.COLOR_CORRECTION_GAINS,
            RggbChannelVector(gains[0], gains[1], gains[1], gains[2])
        )
        camera2Control.setCaptureRequestOptions(options.build())
        true
    }.getOrDefault(false)

    fun reset(controller: LifecycleCameraController): Boolean = runCatching {
        val cameraControl = controller.cameraControl ?: return false
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            .build()
        Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(options)
        true
    }.getOrDefault(false)

    // Approximate Planckian-locus RGB gains; the device ISP still performs its colour pipeline.
    private fun gainsForKelvin(kelvin: Int): FloatArray {
        val temperature = (kelvin.coerceIn(2000, 10000) / 100.0)
        val red: Double
        val green: Double
        val blue: Double
        if (temperature <= 66.0) {
            red = 255.0
            green = 99.4708025861 * kotlin.math.ln(temperature) - 161.1195681661
            blue = if (temperature <= 19.0) 0.0 else 138.5177312231 * kotlin.math.ln(temperature - 10.0) - 305.0447927307
        } else {
            red = 329.698727446 * Math.pow(temperature - 60.0, -0.1332047592)
            green = 288.1221695283 * Math.pow(temperature - 60.0, -0.0755148492)
            blue = 255.0
        }
        val r = red.coerceIn(1.0, 255.0)
        val g = green.coerceIn(1.0, 255.0)
        val b = blue.coerceIn(1.0, 255.0)
        val max = maxOf(r, g, b)
        return floatArrayOf((max / r).toFloat().coerceIn(1f, 8f), (max / g).toFloat().coerceIn(1f, 8f), (max / b).toFloat().coerceIn(1f, 8f))
    }
}
