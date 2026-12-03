package com.auravex.camera.camera

import kotlin.math.roundToInt

data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

object PhotoCropMath {
    fun centerCrop(width: Int, height: Int, aspectRatio: Float?): CropRect {
        require(width > 0 && height > 0)
        if (aspectRatio == null) return CropRect(0, 0, width, height)
        require(aspectRatio.isFinite() && aspectRatio > 0f)
        val current = width.toFloat() / height
        return if (current > aspectRatio) {
            val cropWidth = (height * aspectRatio).roundToInt().coerceIn(1, width)
            CropRect((width - cropWidth) / 2, 0, cropWidth, height)
        } else {
            val cropHeight = (width / aspectRatio).roundToInt().coerceIn(1, height)
            CropRect(0, (height - cropHeight) / 2, width, cropHeight)
        }
    }

    fun aspectFor(selection: String): Float? = when (selection) {
        "1:1" -> 1f
        "4:5" -> 4f / 5f
        "16:9" -> 16f / 9f
        else -> null
    }
}
