package com.auravex.camera.camera

/** Chooses a conservative SurfaceTexture size for a dedicated physical-sensor preview. */
internal object PhysicalCameraPreviewPolicy {
    internal data class PreviewSize(val width: Int, val height: Int) {
        val pixels: Long get() = width.toLong() * height.toLong()
        val aspectRatio: Double get() = if (height == 0) 0.0 else width.toDouble() / height
    }

    private const val MAX_PREVIEW_PIXELS = 1920L * 1080L
    private const val TARGET_ASPECT_RATIO = 16.0 / 9.0

    /**
     * Selects a stable preview stream no larger than 1080p when possible.
     * Among bounded modes it prefers the largest stream with a 16:9-like ratio.
     * If all modes exceed the budget, it chooses the smallest advertised stream.
     */
    fun chooseSurfaceTextureSize(sizes: List<PreviewSize>): PreviewSize {
        val valid = sizes.filter { it.width > 0 && it.height > 0 }
        require(valid.isNotEmpty()) { "Physical sensor does not advertise a valid preview output size" }
        val bounded = valid.filter { it.pixels <= MAX_PREVIEW_PIXELS }
        val candidates = if (bounded.isNotEmpty()) bounded else valid
        return candidates.sortedWith(
            compareByDescending<PreviewSize> { if (bounded.isEmpty()) -it.pixels else it.pixels }
                .thenBy { kotlin.math.abs(it.aspectRatio - TARGET_ASPECT_RATIO) }
        ).first()
    }
}
