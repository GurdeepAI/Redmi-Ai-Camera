package com.auravex.camera.camera

/**
 * Centralised safety bounds for user-editable camera values.
 *
 * Device-specific limits are applied by the UI from Camera2 characteristics;
 * these bounds are defensive fallbacks for persisted or programmatic values.
 */
object CameraSettingPolicy {
    fun iso(value: Int): Int = value.coerceIn(50, 6400)
    fun exposureTimeNs(value: Long): Long = value.coerceIn(100_000L, 1_000_000_000L)
    fun whiteBalanceKelvin(value: Int): Int = value.coerceIn(2000, 10000)
    fun zoom(value: Float, deviceMaximum: Float = 10f): Float {
        val maximum = if (deviceMaximum.isFinite()) deviceMaximum.coerceAtLeast(1f) else 1f
        return if (value.isFinite()) value.coerceIn(1f, maximum) else 1f
    }
    fun focusDistanceDiopters(value: Float, deviceMaximum: Float): Float {
        val maximum = if (deviceMaximum.isFinite()) deviceMaximum.coerceAtLeast(0f) else 0f
        return if (value.isFinite()) value.coerceIn(0f, maximum) else 0f
    }
    fun exposureCompensation(value: Int, minimum: Int, maximum: Int): Int {
        val lower = minOf(minimum, maximum)
        val upper = maxOf(minimum, maximum)
        return value.coerceIn(lower, upper)
    }
}
