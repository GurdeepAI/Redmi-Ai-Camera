package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalCameraCapturePolicyTest {
    @Test fun prefersHighestResolutionAtOrBelowTwelveMegapixels() {
        val selected = PhysicalCameraCapturePolicy.chooseJpegSize(
            listOf(
                PhysicalCameraCapturePolicy.PixelSize(8000, 6000),
                PhysicalCameraCapturePolicy.PixelSize(4000, 3000),
                PhysicalCameraCapturePolicy.PixelSize(3264, 2448),
                PhysicalCameraCapturePolicy.PixelSize(1920, 1080)
            )
        )
        assertEquals(4000, selected.width)
        assertEquals(3000, selected.height)
    }

    @Test fun prefersFourByThreeWhenPixelCountsAreEqual() {
        val selected = PhysicalCameraCapturePolicy.chooseJpegSize(
            listOf(
                PhysicalCameraCapturePolicy.PixelSize(4000, 3000),
                PhysicalCameraCapturePolicy.PixelSize(4242, 2828)
            )
        )
        assertEquals(4000, selected.width)
        assertEquals(3000, selected.height)
    }

    @Test fun usesSmallestAdvertisedModeWhenAllModesExceedBudget() {
        val selected = PhysicalCameraCapturePolicy.chooseJpegSize(
            listOf(
                PhysicalCameraCapturePolicy.PixelSize(8000, 6000),
                PhysicalCameraCapturePolicy.PixelSize(6000, 4000)
            )
        )
        assertEquals(6000, selected.width)
        assertEquals(4000, selected.height)
    }

    @Test fun rejectsEmptyOrInvalidSizeLists() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            PhysicalCameraCapturePolicy.chooseJpegSize(emptyList())
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            PhysicalCameraCapturePolicy.chooseJpegSize(listOf(PhysicalCameraCapturePolicy.PixelSize(0, 0)))
        }
    }
}
