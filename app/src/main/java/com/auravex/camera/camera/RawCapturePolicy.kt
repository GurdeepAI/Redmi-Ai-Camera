package com.auravex.camera.camera

data class RawOutputSize(val width: Int, val height: Int) {
    val pixelCount: Long get() = width.toLong() * height.toLong()
}

object RawCapturePolicy {
    fun selectLargestUsableSize(sizes: List<RawOutputSize>): RawOutputSize? =
        sizes.asSequence()
            .filter { it.width > 0 && it.height > 0 }
            .maxByOrNull { it.pixelCount }

    fun isCaptureAvailable(rawCapabilityAdvertised: Boolean, sizes: List<RawOutputSize>): Boolean =
        rawCapabilityAdvertised && selectLargestUsableSize(sizes) != null
}
