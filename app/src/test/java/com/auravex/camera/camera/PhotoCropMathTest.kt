package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCropMathTest {
    @Test fun originalKeepsFullImage() {
        assertEquals(CropRect(0, 0, 4000, 3000), PhotoCropMath.centerCrop(4000, 3000, null))
    }

    @Test fun squareCropCentersOnLandscapeAndPortrait() {
        assertEquals(CropRect(500, 0, 3000, 3000), PhotoCropMath.centerCrop(4000, 3000, 1f))
        assertEquals(CropRect(0, 500, 3000, 3000), PhotoCropMath.centerCrop(3000, 4000, 1f))
    }

    @Test fun portraitAndWideRatiosFitWithinSource() {
        val portrait = PhotoCropMath.centerCrop(4000, 3000, 4f / 5f)
        assertEquals(2400, portrait.width)
        assertEquals(3000, portrait.height)
        val wide = PhotoCropMath.centerCrop(3000, 4000, 16f / 9f)
        assertEquals(3000, wide.width)
        assertEquals(1688, wide.height)
    }

    @Test fun mapsEditorCropChoices() {
        assertTrue(PhotoCropMath.aspectFor("Original") == null)
        assertEquals(1f, PhotoCropMath.aspectFor("1:1")!!, 0f)
        assertEquals(0.8f, PhotoCropMath.aspectFor("4:5")!!, 0.0001f)
        assertEquals(16f / 9f, PhotoCropMath.aspectFor("16:9")!!, 0.0001f)
    }

    @Test fun rejectsInvalidDimensionsAndAspect() {
        assertThrows(IllegalArgumentException::class.java) { PhotoCropMath.centerCrop(0, 20, null) }
        assertThrows(IllegalArgumentException::class.java) { PhotoCropMath.centerCrop(20, 20, 0f) }
    }
}