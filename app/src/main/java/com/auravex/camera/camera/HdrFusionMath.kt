package com.auravex.camera.camera

import kotlin.math.exp

/** Display-referred three-image exposure fusion; frames must be aligned. */
object HdrFusionMath {
    fun fuse(under: IntArray, base: IntArray, over: IntArray): IntArray =
        IntArray(base.size).also { fuseInto(under, base, over, it) }

    fun fuseInto(under: IntArray, base: IntArray, over: IntArray, output: IntArray) {
        require(under.size == base.size && base.size == over.size && over.size == output.size) {
            "HDR frames and output must have matching dimensions"
        }
        for (i in base.indices) {
            val p = intArrayOf(under[i], base[i], over[i])
            val weights = DoubleArray(3) { weight(p[it]) }
            val total = weights.sum().coerceAtLeast(1e-8)
            fun channel(shift: Int): Int =
                (p.indices.sumOf { ((p[it] ushr shift) and 0xff) * weights[it] } / total)
                    .toInt().coerceIn(0, 255)
            output[i] = (0xff shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }

    private fun weight(pixel: Int): Double {
        val r = ((pixel ushr 16) and 0xff) / 255.0
        val g = ((pixel ushr 8) and 0xff) / 255.0
        val b = (pixel and 0xff) / 255.0
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (y - 0.5) / 0.22
        return exp(-0.5 * z * z) + 1e-4
    }
}
