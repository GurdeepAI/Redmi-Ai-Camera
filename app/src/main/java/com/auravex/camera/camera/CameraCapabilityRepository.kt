package com.auravex.camera.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.graphics.ImageFormat

data class CameraDeviceSummary(
    val id: String,
    val facing: String,
    val physicalCameraIds: List<String>,
    val focalLengthsMm: List<Float>,
    val megapixels: Double,
    val rawSupported: Boolean,
    val rawOutputSizes: List<String>,
    val videoOutputSizes: List<String>,
    val targetFpsRanges: List<String>,
    val manualSensor: Boolean,
    val manualPostProcessing: Boolean,
    val opticalStabilization: Boolean,
    val minimumFocusDistanceDiopters: Float,
    val isoRange: IntRange?,
    val exposureRangeNs: LongRange?,
    val exposureCompensationRange: IntRange,
    val exposureCompensationStep: Float,
    val maxDigitalZoom: Float,
    val hardwareLevel: String
)
class CameraCapabilityRepository(context: Context) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    fun discover(): List<CameraDeviceSummary> = runCatching {
        manager.cameraIdList.map { id ->
            val c = manager.getCameraCharacteristics(id)
            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(ImageFormat.JPEG) ?: emptyArray()
            val largest = sizes.maxByOrNull { it.width.toLong() * it.height }
            val pixels = largest?.let { it.width.toDouble() * it.height } ?: 0.0
            val rawSizes = map?.getOutputSizes(ImageFormat.RAW_SENSOR)
                ?.sortedByDescending { it.width.toLong() * it.height }
                ?.map { "${it.width}×${it.height}" }.orEmpty()
            val videoSizes = runCatching {
                map?.getOutputSizes(android.media.MediaRecorder::class.java)
                    ?.sortedByDescending { it.width.toLong() * it.height }
                    ?.take(8)
                    ?.map { "${it.width}×${it.height}" }.orEmpty()
            }.getOrDefault(emptyList())
            val fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { "${it.lower}–${it.upper} fps" }.orEmpty()
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Back"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                else -> "Unknown"
            }
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            val raw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            val manual = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val manualPost = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)
            val stabilizationModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
            val ois = stabilizationModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
            val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
                else -> "Unknown"
            }
            CameraDeviceSummary(
                id = id,
                facing = facing,
                physicalCameraIds = c.physicalCameraIds.toList(),
                focalLengthsMm = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty(),
                megapixels = pixels / 1_000_000.0,
                rawSupported = raw && rawSizes.isNotEmpty(),
                rawOutputSizes = rawSizes,
                videoOutputSizes = videoSizes,
                targetFpsRanges = fpsRanges,
                manualSensor = manual,
                manualPostProcessing = manualPost,
                opticalStabilization = ois,
                minimumFocusDistanceDiopters = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
                isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { it.lower..it.upper },
                exposureRangeNs = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { it.lower..it.upper },
                exposureCompensationRange = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)?.let { it.lower..it.upper } ?: (0..0),
                exposureCompensationStep = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.let { if (it.denominator != 0) it.numerator.toFloat() / it.denominator else 0f } ?: 0f,
                maxDigitalZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f,
                hardwareLevel = level
            )
        }
    }.getOrDefault(emptyList())
}
