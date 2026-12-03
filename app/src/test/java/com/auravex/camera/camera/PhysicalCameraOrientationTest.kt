package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalCameraOrientationTest {
    @Test fun rearCameraTracksAllDisplayRotations() {
        assertEquals(90, PhysicalCameraOrientation.jpegOrientation(90, 0, false))
        assertEquals(180, PhysicalCameraOrientation.jpegOrientation(90, 90, false))
        assertEquals(270, PhysicalCameraOrientation.jpegOrientation(90, 180, false))
        assertEquals(0, PhysicalCameraOrientation.jpegOrientation(90, 270, false))
    }

    @Test fun frontCameraUsesMirroredRotationConvention() {
        assertEquals(90, PhysicalCameraOrientation.jpegOrientation(90, 0, true))
        assertEquals(0, PhysicalCameraOrientation.jpegOrientation(90, 90, true))
        assertEquals(270, PhysicalCameraOrientation.jpegOrientation(90, 180, true))
        assertEquals(180, PhysicalCameraOrientation.jpegOrientation(90, 270, true))
    }

    @Test fun normalizesUnexpectedOrientationValues() {
        assertEquals(90, PhysicalCameraOrientation.jpegOrientation(450, 0, false))
        assertEquals(270, PhysicalCameraOrientation.jpegOrientation(90, -180, false))
    }
}
