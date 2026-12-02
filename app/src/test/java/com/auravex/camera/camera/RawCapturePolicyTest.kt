package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RawCapturePolicyTest {
    @Test fun selectsLargestPositiveRawOutputSize() {
        val selected = RawCapturePolicy.selectLargestUsableSize(
            listOf(RawOutputSize(0, 4000), RawOutputSize(4000, 3000), RawOutputSize(8000, 6000), RawOutputSize(-1, 100))
        )
        assertEquals(RawOutputSize(8000, 6000), selected)
    }

    @Test fun returnsNullWhenNoUsableRawOutputSizeExists() {
        assertNull(RawCapturePolicy.selectLargestUsableSize(listOf(RawOutputSize(0, 0), RawOutputSize(-10, 20))))
    }

    @Test fun requiresBothRawCapabilityAndOutputSize() {
        val sizes = listOf(RawOutputSize(4000, 3000))
        assertTrue(RawCapturePolicy.isCaptureAvailable(true, sizes))
        assertFalse(RawCapturePolicy.isCaptureAvailable(false, sizes))
        assertFalse(RawCapturePolicy.isCaptureAvailable(true, emptyList()))
    }
}
