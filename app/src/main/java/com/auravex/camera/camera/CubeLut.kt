package com.auravex.camera.camera

import java.io.InputStream
import kotlin.math.pow

/** Immutable, validated 3D RGB LUT in .cube red-fastest ordering. */
data class CubeLut(val size: Int, val rgb: FloatArray, val title: String = "Custom LUT") {
    init {
        require(size in 2..64) { "LUT size must be between 2 and 64" }
        require(rgb.size == size * size * size * 3) { "LUT data count does not match its dimensions" }
        require(rgb.all { it.isFinite() }) { "LUT contains invalid numbers" }
    }

    fun atlasRgba(): ByteArray {
        val out = ByteArray(size * size * size * 4)
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            val src = ((b * size + g) * size + r) * 3
            val dst = (g * size * size + b * size + r) * 4
            out[dst] = channel(rgb[src])
            out[dst + 1] = channel(rgb[src + 1])
            out[dst + 2] = channel(rgb[src + 2])
            out[dst + 3] = 0xff.toByte()
        }
        return out
    }

    private fun channel(value: Float) = (value.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()

    companion object {
        fun parse(input: InputStream, fallbackTitle: String = "Imported LUT"): CubeLut =
            input.bufferedReader().use { reader ->
                var size = 0
                var title = fallbackTitle
                var domainMin = floatArrayOf(0f, 0f, 0f)
                var domainMax = floatArrayOf(1f, 1f, 1f)
                val values = ArrayList<Float>()
                reader.forEachLine { raw ->
                    val line = raw.substringBefore('#').trim()
                    if (line.isBlank()) return@forEachLine
                    when {
                        line.startsWith("TITLE", true) -> title = line.substringAfter("TITLE").trim().trim('"').ifBlank { fallbackTitle }
                        line.startsWith("LUT_3D_SIZE", true) -> size = line.substringAfter("LUT_3D_SIZE").trim().toIntOrNull()
                            ?: error("Invalid LUT_3D_SIZE")
                        line.startsWith("DOMAIN_MIN", true) -> domainMin = triple(line.substringAfter("DOMAIN_MIN"))
                        line.startsWith("DOMAIN_MAX", true) -> domainMax = triple(line.substringAfter("DOMAIN_MAX"))
                        line.startsWith("LUT_1D_SIZE", true) -> error("1D LUT files are not supported; import a 3D .cube LUT")
                        line.firstOrNull()?.let { it == '-' || it == '.' || it.isDigit() } == true -> {
                            val components = line.split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
                            require(components.size == 3 && components.all { it.isFinite() }) { "Invalid RGB entry in .cube file" }
                            for (i in 0..2) {
                                val range = domainMax[i] - domainMin[i]
                                require(range > 0f) { "Invalid LUT domain" }
                                values += ((components[i] - domainMin[i]) / range).coerceIn(0f, 1f)
                            }
                        }
                    }
                }
                require(size in 2..64) { "LUT_3D_SIZE must be between 2 and 64" }
                require(values.size == size * size * size * 3) {
                    "Expected ${size * size * size} RGB entries, found ${values.size / 3}"
                }
                CubeLut(size, values.toFloatArray(), title)
            }

        private fun triple(text: String): FloatArray {
            val parts = text.trim().split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
            require(parts.size == 3 && parts.all { it.isFinite() }) { "Invalid DOMAIN declaration" }
            return parts.toFloatArray()
        }

        fun preset(name: String, size: Int = 17): CubeLut {
            require(size in 2..64)
            val values = FloatArray(size * size * size * 3)
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                var red = r.toFloat() / (size - 1)
                var green = g.toFloat() / (size - 1)
                var blue = b.toFloat() / (size - 1)
                val luma = 0.2126f * red + 0.7152f * green + 0.0722f * blue
                when (name) {
                    "Warm" -> { red = (red * 1.07f + 0.025f).coerceAtMost(1f); blue = (blue * 0.91f).coerceAtLeast(0f) }
                    "Cool" -> { red *= 0.92f; blue = (blue * 1.08f + 0.025f).coerceAtMost(1f) }
                    "Film" -> {
                        red = (red * 0.94f + 0.035f).coerceIn(0f, 1f)
                        green = (green * 0.97f + 0.018f).coerceIn(0f, 1f)
                        blue = (blue * 0.90f + 0.045f).coerceIn(0f, 1f)
                    }
                    "Mono" -> { red = luma; green = luma; blue = luma }
                    "Vivid" -> {
                        red = ((red - 0.5f) * 1.18f + 0.5f).coerceIn(0f, 1f)
                        green = ((green - 0.5f) * 1.18f + 0.5f).coerceIn(0f, 1f)
                        blue = ((blue - 0.5f) * 1.18f + 0.5f).coerceIn(0f, 1f)
                    }
                }
                val offset = ((b * size + g) * size + r) * 3
                values[offset] = red; values[offset + 1] = green; values[offset + 2] = blue
            }
            return CubeLut(size, values, name)
        }
    }
}
