package com.auravex.camera.camera

/** Small-image separable box blur used for the portrait background layer. */
object PortraitBlurMath {
    fun blur(pixels:IntArray,width:Int,height:Int,radius:Int,passes:Int=1):IntArray{
        require(width>0&&height>0&&pixels.size==width*height){"Invalid blur image dimensions"}
        require(radius>=0&&passes>=1){"Invalid blur parameters"}
        if(radius==0)return pixels.copyOf()
        var source=pixels.copyOf()
        repeat(passes){
            val horizontal=IntArray(source.size)
            for(y in 0 until height){
                var sr=0;var sg=0;var sb=0
                for(k in -radius..radius){
                    val p=source[y*width+k.coerceIn(0,width-1)]
                    sr+=p ushr 16 and 255;sg+=p ushr 8 and 255;sb+=p and 255
                }
                val count=radius*2+1
                for(x in 0 until width){
                    horizontal[y*width+x]=(0xff shl 24) or ((sr/count) shl 16) or ((sg/count) shl 8) or (sb/count)
                    val remove=source[y*width+(x-radius).coerceIn(0,width-1)]
                    val add=source[y*width+(x+radius+1).coerceIn(0,width-1)]
                    sr+=(add ushr 16 and 255)-(remove ushr 16 and 255)
                    sg+=(add ushr 8 and 255)-(remove ushr 8 and 255)
                    sb+=(add and 255)-(remove and 255)
                }
            }
            val vertical=IntArray(source.size)
            for(x in 0 until width){
                var sr=0;var sg=0;var sb=0
                for(k in -radius..radius){
                    val p=horizontal[k.coerceIn(0,height-1)*width+x]
                    sr+=p ushr 16 and 255;sg+=p ushr 8 and 255;sb+=p and 255
                }
                val count=radius*2+1
                for(y in 0 until height){
                    vertical[y*width+x]=(0xff shl 24) or ((sr/count) shl 16) or ((sg/count) shl 8) or (sb/count)
                    val remove=horizontal[(y-radius).coerceIn(0,height-1)*width+x]
                    val add=horizontal[(y+radius+1).coerceIn(0,height-1)*width+x]
                    sr+=(add ushr 16 and 255)-(remove ushr 16 and 255)
                    sg+=(add ushr 8 and 255)-(remove ushr 8 and 255)
                    sb+=(add and 255)-(remove and 255)
                }
            }
            source=vertical
        }
        return source
    }
}
