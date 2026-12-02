package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrFusionMathTest {
    @Test fun favorsWellExposedMidtones() {
        val pixel = HdrFusionMath.fuse(
            intArrayOf(0xff101010.toInt()),
            intArrayOf(0xff808080.toInt()),
            intArrayOf(0xfff8f8f8.toInt())
        ).single()
        assertTrue((pixel and 0xff) in 90..150)
    }

    @Test fun preservesOpaqueAlphaAndPixelCount() {
        val result = HdrFusionMath.fuse(
            intArrayOf(0xff404040.toInt(), 0xff505050.toInt()),
            intArrayOf(0xff808080.toInt(), 0xff909090.toInt()),
            intArrayOf(0xffc0c0c0.toInt(), 0xffd0d0d0.toInt())
        )
        assertEquals(2, result.size)
        assertEquals(0xff, result[0] ushr 24)
        assertEquals(0xff, result[1] ushr 24)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDifferentFrameSizes() {
        HdrFusionMath.fuse(intArrayOf(1), intArrayOf(1, 2), intArrayOf(1))
    }
}
