package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalCameraPreviewPolicyTest {
    @Test fun prefersLargestSixteenByNinePreviewWithinFullHdBudget() {
        val selected = PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(
            listOf(
                PhysicalCameraPreviewPolicy.PreviewSize(3840, 2160),
                PhysicalCameraPreviewPolicy.PreviewSize(1920, 1080),
                PhysicalCameraPreviewPolicy.PreviewSize(1280, 720),
                PhysicalCameraPreviewPolicy.PreviewSize(1440, 1080)
            )
        )
        assertEquals(1920, selected.width)
        assertEquals(1080, selected.height)
    }

    @Test fun choosesSmallestModeWhenEveryAdvertisedModeExceedsBudget() {
        val selected = PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(
            listOf(
                PhysicalCameraPreviewPolicy.PreviewSize(3840, 2160),
                PhysicalCameraPreviewPolicy.PreviewSize(2560, 1440)
            )
        )
        assertEquals(2560, selected.width)
        assertEquals(1440, selected.height)
    }

    @Test fun ignoresInvalidSizesWhenValidModesAreAvailable() {
        val selected = PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(
            listOf(
                PhysicalCameraPreviewPolicy.PreviewSize(0, 1080),
                PhysicalCameraPreviewPolicy.PreviewSize(1920, 1080),
                PhysicalCameraPreviewPolicy.PreviewSize(-1, 720)
            )
        )
        assertEquals(1920, selected.width)
        assertEquals(1080, selected.height)
    }

    @Test fun rejectsEmptyAndInvalidOutputLists() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(emptyList())
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            PhysicalCameraPreviewPolicy.chooseSurfaceTextureSize(
                listOf(PhysicalCameraPreviewPolicy.PreviewSize(-1, 720))
            )
        }
    }
}
