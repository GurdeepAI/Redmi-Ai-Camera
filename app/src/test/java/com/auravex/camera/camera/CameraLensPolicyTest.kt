package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLensPolicyTest {
    private fun camera(
        id: String,
        facing: String,
        focal: List<Float>,
        physical: List<String> = emptyList()
    ) = CameraDeviceSummary(
        id = id,
        facing = facing,
        physicalCameraIds = physical,
        focalLengthsMm = focal,
        megapixels = 12.0,
        rawSupported = false,
        rawOutputSizes = emptyList(),
        videoOutputSizes = emptyList(),
        targetFpsRanges = emptyList(),
        manualSensor = false,
        manualPostProcessing = false,
        opticalStabilization = false,
        minimumFocusDistanceDiopters = 0f,
        isoRange = null,
        exposureRangeNs = null,
        exposureCompensationRange = 0..0,
        exposureCompensationStep = 0f,
        maxDigitalZoom = 1f,
        hardwareLevel = "Limited"
    )

    @Test fun labelsRearLensesFromOpticalFocalLength() {
        val result = CameraLensPolicy.options(
            listOf(
                camera("wide", "Back", listOf(4.2f)),
                camera("ultra", "Back", listOf(1.8f)),
                camera("tele", "Back", listOf(7.0f)),
                camera("front", "Front", listOf(3.0f))
            )
        )
        assertEquals(listOf("Ultra-wide", "Wide", "Tele", "Front"), result.map { it.label })
    }

    @Test fun excludesUnknownFacingAndDeduplicatesCameraIds() {
        val result = CameraLensPolicy.options(
            listOf(
                camera("rear", "Back", listOf(4.0f)),
                camera("rear", "Back", listOf(4.5f)),
                camera("other", "External", listOf(8.0f))
            )
        )
        assertEquals(1, result.size)
        assertEquals("rear", result.single().cameraId)
    }

    @Test fun preservesPhysicalIdsAsMetadataWhileSelectingOnlyLogicalCameraXDevice() {
        val result = CameraLensPolicy.options(listOf(camera("logical", "Back", listOf(4.0f), listOf("0a", "0b"))))
        assertEquals(listOf("0a", "0b"), result.single().physicalIds)
        assertTrue(CameraLensPolicy.isCameraXSelectable(result.single()))
    }

    @Test fun logicalMultiCameraIsNotPresentedAsAnIndividuallySelectableLens() {
        val option = CameraLensPolicy.options(
            listOf(camera("logical", "Back", listOf(1.8f, 4.2f), listOf("ultra", "wide")))
        ).single()
        assertEquals("Multi-camera", option.label)
        assertEquals(null, option.focalLengthMm)
        assertEquals(listOf("ultra", "wide"), option.physicalIds)
    }

    @Test fun focalLengthLabelIsStable() {
        assertEquals("4.2 mm", CameraLensPolicy.focalLabel(4.2f))
        assertEquals("Focal length unavailable", CameraLensPolicy.focalLabel(null))
    }

    @Test fun allOptionsHaveASelectableCameraId() {
        val result = CameraLensPolicy.options(listOf(camera("rear", "Back", listOf(4.0f))))
        assertFalse(result.any { it.cameraId.isBlank() })
    }
}
