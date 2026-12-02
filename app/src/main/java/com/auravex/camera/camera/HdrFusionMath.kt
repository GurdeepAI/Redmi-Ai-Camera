package com.auravex.camera.camera

import kotlin.math.exp

/** Display-referred three-image exposure fusion; frames must be aligned. */
object HdrFusionMath {
    fun fuse(under: IntArray, base: IntArray, over: IntArray): IntArray =
        IntArray(base.size).also { fuseInto(under, base, over, it) }

    /** Writes into a caller-owned buffer so scanline processing allocates no per-pixel objects. */
    fun fuseInto(under: IntArray, base: IntArray, over: IntArray, output: IntArray) {
        require(under.size == base.size && base.size == over.size && over.size == output.size) {
            "HDR frames and output must have matching dimensions"
        }
        for (i in base.indices) {
            val p0 = under[i]
            val p1 = base[i]
            val p2 = over[i]
            val w0 = weight(p0)
            val w1 = weight(p1)
            val w2 = weight(p2)
            val total = (w0 + w1 + w2).coerceAtLeast(1e-8)
            val r = blend(p0, p1, p2, w0, w1, w2, total, 16)
            val g = blend(p0, p1, p2, w0, w1, w2, total, 8)
            val b = blend(p0, p1, p2, w0, w1, w2, total, 0)
            output[i] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun blend(p0: Int, p1: Int, p2: Int, w0: Double, w1: Double, w2: Double, total: Double, shift: Int): Int =
        ((((p0 ushr shift) and 0xff) * w0 +
            ((p1 ushr shift) and 0xff) * w1 +
            ((p2 ushr shift) and 0xff) * w2) / total).toInt().coerceIn(0, 255)

    private fun weight(pixel: Int): Double {
        val r = ((pixel ushr 16) and 0xff) / 255.0
        val g = ((pixel ushr 8) and 0xff) / 255.0
        val b = (pixel and 0xff) / 255.0
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (y - 0.5) / 0.22
        return exp(-0.5 * z * z) + 1e-4
    }
}
