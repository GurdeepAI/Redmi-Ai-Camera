package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream

class CubeLutTest {
    @Test fun parsesIdentityCubeAndPreservesTitle() {
        val cube = """
            TITLE "Identity"
            LUT_3D_SIZE 2
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent()
        val lut = CubeLut.parse(ByteArrayInputStream(cube.toByteArray()))
        assertEquals("Identity", lut.title)
        assertEquals(2, lut.size)
        assertEquals(24, lut.atlasRgba().size)
        assertEquals(0f, lut.rgb[0], 0f)
        assertEquals(1f, lut.rgb[3], 0f)
    }

    @Test fun normalizesDeclaredDomain() {
        val cube = """
            LUT_3D_SIZE 2
            DOMAIN_MIN 16 16 16
            DOMAIN_MAX 235 235 235
            16 16 16
            235 16 16
            16 235 16
            235 235 16
            16 16 235
            235 16 235
            16 235 235
            235 235 235
        """.trimIndent()
        val lut = CubeLut.parse(ByteArrayInputStream(cube.toByteArray()))
        assertEquals(0f, lut.rgb.first(), 0f)
        assertEquals(1f, lut.rgb.last(), 0f)
    }

    @Test fun rejectsMissingEntriesAndOneDimensionalLuts() {
        assertThrows(IllegalArgumentException::class.java) {
            CubeLut.parse(ByteArrayInputStream("LUT_3D_SIZE 2\n0 0 0".toByteArray()))
        }
        assertThrows(IllegalStateException::class.java) {
            CubeLut.parse(ByteArrayInputStream("LUT_1D_SIZE 2".toByteArray()))
        }
    }

    @Test fun builtInPresetsHaveValidAtlasDimensions() {
        listOf("Warm", "Cool", "Film", "Mono", "Vivid").forEach { name ->
            val lut = CubeLut.preset(name, 4)
            assertEquals(4, lut.size)
            assertEquals(4 * 4 * 4 * 4, lut.atlasRgba().size)
        }
    }
}