package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraSettingPolicyTest {
    @Test fun isoIsBoundedToDefensiveSensorRange() {
        assertEquals(50, CameraSettingPolicy.iso(1))
        assertEquals(6400, CameraSettingPolicy.iso(9000))
        assertEquals(800, CameraSettingPolicy.iso(800))
    }

    @Test fun exposureTimeIsBounded() {
        assertEquals(100_000L, CameraSettingPolicy.exposureTimeNs(0L))
        assertEquals(1_000_000_000L, CameraSettingPolicy.exposureTimeNs(Long.MAX_VALUE))
        assertEquals(12_000_000L, CameraSettingPolicy.exposureTimeNs(12_000_000L))
    }

    @Test fun whiteBalanceIsBounded() {
        assertEquals(2000, CameraSettingPolicy.whiteBalanceKelvin(-100))
        assertEquals(10000, CameraSettingPolicy.whiteBalanceKelvin(15000))
        assertEquals(5600, CameraSettingPolicy.whiteBalanceKelvin(5600))
    }

    @Test fun zoomHandlesInvalidAndDeviceSpecificMaximums() {
        assertEquals(1f, CameraSettingPolicy.zoom(Float.NaN), 0f)
        assertEquals(1f, CameraSettingPolicy.zoom(0.5f), 0f)
        assertEquals(3f, CameraSettingPolicy.zoom(8f, 3f), 0f)
        assertEquals(1f, CameraSettingPolicy.zoom(2f, Float.NaN), 0f)
    }

    @Test fun focusDistanceHandlesInvalidValuesAndHardwareMaximum() {
        assertEquals(0f, CameraSettingPolicy.focusDistanceDiopters(Float.NaN, 8f), 0f)
        assertEquals(0f, CameraSettingPolicy.focusDistanceDiopters(-1f, 8f), 0f)
        assertEquals(4f, CameraSettingPolicy.focusDistanceDiopters(9f, 4f), 0f)
        assertEquals(2f, CameraSettingPolicy.focusDistanceDiopters(2f, 4f), 0f)
    }

    @Test fun whiteBalanceGainsAreValidForCamera2() {
        listOf(1000, 2000, 3200, 5500, 6500, 10000, 15000).forEach { kelvin ->
            val gains = WhiteBalanceGains.forKelvin(kelvin)
            assertEquals(3, gains.size)
            gains.forEach { gain ->
                assertEquals(true, gain.isFinite())
                assertEquals(true, gain >= 1f)
                assertEquals(true, gain <= 8f)
            }
        }
    }

    @Test fun exposureCompensationSupportsReversedInputBounds() {
        assertEquals(2, CameraSettingPolicy.exposureCompensation(8, 2, -2))
        assertEquals(1, CameraSettingPolicy.exposureCompensation(1, -2, 2))
    }

    @Test fun exposureCompensationClampsToReportedDeviceRange() {
        assertEquals(-4, CameraSettingPolicy.exposureCompensation(-20, -4, 4))
        assertEquals(4, CameraSettingPolicy.exposureCompensation(20, -4, 4))
        assertEquals(0, CameraSettingPolicy.exposureCompensation(0, 0, 0))
    }
}
