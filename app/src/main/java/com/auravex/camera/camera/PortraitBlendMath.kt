package com.auravex.camera.camera

/** Confidence-weighted foreground/background composite with a feathered edge. */
object PortraitBlendMath {
    fun blend(foreground:Int,background:Int,confidence:Float):Int{
        val a=confidence.coerceIn(0f,1f);val inverse=1f-a
        val r=(((foreground ushr 16 and 255)*a)+((background ushr 16 and 255)*inverse)).toInt().coerceIn(0,255)
        val g=(((foreground ushr 8 and 255)*a)+((background ushr 8 and 255)*inverse)).toInt().coerceIn(0,255)
        val b=(((foreground and 255)*a)+((background and 255)*inverse)).toInt().coerceIn(0,255)
        return (0xff shl 24) or (r shl 16) or (g shl 8) or b
    }
}
