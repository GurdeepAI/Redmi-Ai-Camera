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
            val gains = WhiteBalanceGains.forKelvin(whiteBalanceKelvin)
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

}
