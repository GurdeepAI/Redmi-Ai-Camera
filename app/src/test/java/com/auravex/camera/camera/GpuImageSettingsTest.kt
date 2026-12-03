package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class GpuImageSettingsTest {
    @Test fun defaultsAreMildAndBounded() {
        val settings = GpuImageSettings().bounded()
        assertEquals(0.12f, settings.exposure, 0f)
        assertEquals(1.08f, settings.contrast, 0f)
        assertEquals(1.04f, settings.saturation, 0f)
        assertEquals(0.18f, settings.sharpening, 0f)
        assertEquals(0f, settings.denoise, 0f)
    }

    @Test fun clampsExtremeValuesAndNegativeContrast() {
        val settings = GpuImageSettings(9f, -2f, 8f, -1f, 4f).bounded()
        assertEquals(2f, settings.exposure, 0f)
        assertEquals(0.25f, settings.contrast, 0f)
        assertEquals(2f, settings.saturation, 0f)
        assertEquals(0f, settings.sharpening, 0f)
        assertEquals(1f, settings.denoise, 0f)
    }

    @Test fun preservesExplicitNeutralSettings() {
        val settings = GpuImageSettings(0f, 1f, 1f, 0f).bounded()
        assertEquals(0f, settings.exposure, 0f)
        assertEquals(1f, settings.contrast, 0f)
        assertEquals(1f, settings.saturation, 0f)
        assertEquals(0f, settings.sharpening, 0f)
    }
}