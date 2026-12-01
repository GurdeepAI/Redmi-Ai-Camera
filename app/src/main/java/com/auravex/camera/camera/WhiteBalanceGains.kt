package com.auravex.camera.camera

import kotlin.math.pow

/**
 * Approximate colour-temperature to Camera2 RGGB gains conversion.
 *
 * This is a display-oriented approximation, not a calibrated sensor profile.
 * Device-specific calibration is still required before treating Kelvin values
 * as colour-accurate. Camera2 channel gains must be >= 1.
 */
object WhiteBalanceGains {
    fun forKelvin(kelvin: Int): FloatArray {
        val temperature = kelvin.coerceIn(2000, 10000).toDouble() / 100.0

        val red: Double
        val green: Double
        val blue: Double

        if (temperature <= 66.0) {
            red = 255.0
            green = (99.4708025861 * kotlin.math.ln(temperature) - 161.1195681661)
                .coerceIn(0.0, 255.0)
            blue = if (temperature <= 19.0) {
                0.0
            } else {
                (138.5177312231 * kotlin.math.ln(temperature - 10.0) - 305.0447927307)
                    .coerceIn(0.0, 255.0)
            }
        } else {
            red = (329.698727446 * (temperature - 60.0).pow(-0.1332047592))
                .coerceIn(0.0, 255.0)
            green = (288.1221695283 * (temperature - 60.0).pow(-0.0755148492))
                .coerceIn(0.0, 255.0)
            blue = 255.0
        }

        val safeRed = red.coerceAtLeast(1.0)
        val safeGreen = green.coerceAtLeast(1.0)
        val safeBlue = blue.coerceAtLeast(1.0)
        val greenReference = safeGreen
        val redGain = (greenReference / safeRed).coerceIn(1.0, 8.0)
        val blueGain = (greenReference / safeBlue).coerceIn(1.0, 8.0)

        return floatArrayOf(redGain.toFloat(), 1.0f, blueGain.toFloat())
    }
}
