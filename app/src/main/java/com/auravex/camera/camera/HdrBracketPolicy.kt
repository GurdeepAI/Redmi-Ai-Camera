package com.auravex.camera.camera

/**
 * Builds a conservative three-frame exposure bracket using the camera's
 * advertised AE compensation range. Values are compensation *indices*,
 * not EV values; callers must multiply by the advertised step for display.
 */
object HdrBracketPolicy {
    data class Bracket(val underexposedIndex: Int, val baseIndex: Int, val overexposedIndex: Int) {
        fun asList(): List<Int> = listOf(underexposedIndex, baseIndex, overexposedIndex)
    }

    fun create(
        range: IntRange,
        compensationStepEv: Float,
        baseIndex: Int = 0,
        separationEv: Float = 2f
    ): Bracket? {
        if (!compensationStepEv.isFinite() || compensationStepEv <= 0f) return null
        if (!separationEv.isFinite() || separationEv <= 0f) return null
        if (range.isEmpty() || range.first == range.last) return null

        val center = baseIndex.coerceIn(range.first, range.last)
        val requestedSteps = kotlin.math.ceil(separationEv / compensationStepEv).toInt().coerceAtLeast(1)
        val under = (center - requestedSteps).coerceAtLeast(range.first)
        val over = (center + requestedSteps).coerceAtMost(range.last)
        if (under == center || over == center || under == over) return null
        return Bracket(under, center, over)
    }
}
