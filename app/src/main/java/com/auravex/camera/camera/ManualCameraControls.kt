package com.auravex.camera.camera

import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.RggbChannelVector
import android.util.Log
import java.util.concurrent.Executor
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.view.LifecycleCameraController

/** Applies manual values to CameraX's repeating Camera2 request. */
@OptIn(ExperimentalCamera2Interop::class)
object ManualCameraControls {
    fun apply(
        controller: LifecycleCameraController,
        iso: Int,
        exposureTimeNs: Long,
        whiteBalanceKelvin: Int,
        manualExposure: Boolean,
        manualWhiteBalance: Boolean,
        manualFocus: Boolean = false,
        focusDistanceDiopters: Float = 0f,
        onResult: (Boolean) -> Unit = {}
    ): Boolean = runCatching {
        val cameraControl = controller.cameraControl ?: return false
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                if (manualExposure) CaptureRequest.CONTROL_AE_MODE_OFF else CaptureRequest.CONTROL_AE_MODE_ON
            )
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                if (manualWhiteBalance) CaptureRequest.CONTROL_AWB_MODE_OFF else CaptureRequest.CONTROL_AWB_MODE_AUTO
            )
        if (manualExposure) {
            options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.coerceIn(50, 6400))
            options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureTimeNs.coerceIn(100_000L, 1_000_000_000L))
        }
        if (manualFocus) {
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            options.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistanceDiopters.coerceAtLeast(0f))
        } else {
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
        if (manualWhiteBalance) {
            val gains = gainsForKelvin(whiteBalanceKelvin)
            options.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            options.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_GAINS, RggbChannelVector(gains[0], gains[1], gains[1], gains[2]))
        }
        val future = Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(options.build())
        future.addListener({
            val applied = runCatching { future.get(); true }.getOrElse {
                Log.e("AURAVEX_CAMERA", "Manual camera settings were rejected by the device", it)
                false
            }
            onResult(applied)
        }, Executor { command -> command.run() })
        true
    }.getOrDefault(false)

    fun reset(controller: LifecycleCameraController, onResult: (Boolean) -> Unit = {}): Boolean = runCatching {
        val cameraControl = controller.cameraControl ?: return false
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            .build()
        val future = Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(options)
        future.addListener({
            val applied = runCatching { future.get(); true }.getOrElse {
                Log.e("AURAVEX_CAMERA", "Could not restore automatic camera settings", it)
                false
            }
            onResult(applied)
        }, Executor { command -> command.run() })
        true
    }.getOrDefault(false)

    // Approximate Planckian-locus gains. Values are clamped to Camera2's valid gain range.
    private fun gainsForKelvin(kelvin: Int): FloatArray {
        val t = kelvin.coerceIn(2000, 10000) / 100.0
        val red: Double
        val green: Double
        val blue: Double
        if (t <= 66.0) {
            red = 255.0
            green = 99.4708025861 * kotlin.math.ln(t) - 161.1195681661
            blue = if (t <= 19.0) 0.0 else 138.5177312231 * kotlin.math.ln(t - 10.0) - 305.0447927307
        } else {
            red = 329.698727446 * Math.pow(t - 60.0, -0.1332047592)
            green = 288.1221695283 * Math.pow(t - 60.0, -0.0755148492)
            blue = 255.0
        }
        val r = red.coerceIn(1.0, 255.0)
        val g = green.coerceIn(1.0, 255.0)
        val b = blue.coerceIn(1.0, 255.0)
        val maximum = maxOf(r, g, b)
        return floatArrayOf(
            (maximum / r).toFloat().coerceIn(1f, 8f),
            (maximum / g).toFloat().coerceIn(1f, 8f),
            (maximum / b).toFloat().coerceIn(1f, 8f)
        )
    }
}
