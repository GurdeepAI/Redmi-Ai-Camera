package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HdrBracketPolicyTest {
    @Test fun createsSymmetricTwoEvBracketWhenRangeAllows() {
        val result = HdrBracketPolicy.create(-6..6, 1f, baseIndex = 0)
        assertEquals(listOf(-2, 0, 2), result?.asList())
    }

    @Test fun clampsBracketToAdvertisedRange() {
        val result = HdrBracketPolicy.create(-2..3, 1f, baseIndex = 2)
        assertEquals(listOf(0, 2, 3), result?.asList())
    }

    @Test fun rejectsCamerasWithoutUsefulCompensationRange() {
        assertNull(HdrBracketPolicy.create(0..0, 1f))
        assertNull(HdrBracketPolicy.create(-1..1, 0f))
        assertNull(HdrBracketPolicy.create(-1..1, Float.NaN))
    }

    @Test fun rejectsBracketWhenOnlyOneSideCanMove() {
        assertNull(HdrBracketPolicy.create(0..2, 1f, baseIndex = 0))
        assertNull(HdrBracketPolicy.create(-2..0, 1f, baseIndex = 0))
    }

    @Test fun roundsUpToAtLeastRequestedEvSeparation() {
        val result = HdrBracketPolicy.create(-8..8, 0.5f, baseIndex = 0, separationEv = 1.25f)
        assertEquals(listOf(-3, 0, 3), result?.asList())
    }
}
