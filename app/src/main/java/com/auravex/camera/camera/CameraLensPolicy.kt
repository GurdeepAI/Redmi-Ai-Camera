package com.auravex.camera.camera

import java.util.Locale

data class CameraLensOption(
    val cameraId: String,
    val label: String,
    val focalLengthMm: Float?,
    val isBackCamera: Boolean,
    val physicalIds: List<String>
)

/** Builds selectable options only for camera devices CameraX can actually bind. */
object CameraLensPolicy {
    fun options(cameras: List<CameraDeviceSummary>): List<CameraLensOption> =
        cameras.filter { it.facing == "Back" || it.facing == "Front" }
            .map { camera ->
                val focal = camera.focalLengthsMm.singleOrNull()
                CameraLensOption(
                    cameraId = camera.id,
                    label = when {
                        camera.facing == "Front" -> "Front"
                        camera.physicalCameraIds.isNotEmpty() -> "Multi-camera"
                        focal == null -> "Rear ${camera.id}"
                        focal < 2.5f -> "Ultra-wide"
                        focal < 5.5f -> "Wide"
                        focal < 9f -> "Tele"
                        else -> "Long tele"
                    },
                    focalLengthMm = focal,
                    isBackCamera = camera.facing == "Back",
                    physicalIds = camera.physicalCameraIds
                )
            }
            .distinctBy { it.cameraId }
            .sortedWith(compareByDescending<CameraLensOption> { it.isBackCamera }.thenBy { it.focalLengthMm ?: Float.MAX_VALUE })

    fun focalLabel(focalLengthMm: Float?): String =
        focalLengthMm?.let { String.format(Locale.US, "%.1f mm", it) } ?: "Focal length unavailable"

    fun isCameraXSelectable(option: CameraLensOption): Boolean = option.cameraId.isNotBlank()
}
