package com.auravex.camera.camera

/** A small, deterministic policy for keeping direct JPEG capture memory-bounded. */
internal object PhysicalCameraCapturePolicy {
    internal data class PixelSize(val width: Int, val height: Int) {
        val pixels: Long get() = width.toLong() * height.toLong()
        val aspectRatio: Double get() = if (height == 0) 0.0 else width.toDouble() / height
    }

    private const val MAX_CAPTURE_PIXELS = 12_000_000L
    private const val TARGET_ASPECT_RATIO = 4.0 / 3.0

    /**
     * Prefer the highest-resolution 4:3-ish output at or below 12 MP.
     * If the camera only advertises larger outputs, use its smallest output
     * rather than allocating the largest sensor mode by default.
     */
    fun chooseJpegSize(sizes: List<PixelSize>): PixelSize {
        val valid = sizes.filter { it.width > 0 && it.height > 0 }
        require(valid.isNotEmpty()) { "Selected physical sensor has no valid JPEG output size" }
        val bounded = valid.filter { it.pixels <= MAX_CAPTURE_PIXELS }
        val candidates = if (bounded.isNotEmpty()) bounded else valid
        return candidates.sortedWith(
            compareByDescending<PixelSize> { if (bounded.isEmpty()) -it.pixels else it.pixels }
                .thenBy { kotlin.math.abs(it.aspectRatio - TARGET_ASPECT_RATIO) }
        ).first()
    }
}
