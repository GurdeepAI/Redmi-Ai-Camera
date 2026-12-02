package com.auravex.camera.camera

/** Four-frame temporal denoising. Frames must be aligned and identically exposed. */
object NightStackMath {
    fun fuse(frames:List<IntArray>):IntArray {
        require(frames.size==4){"Night stack requires four frames"}
        val size=frames.first().size
        require(frames.all{it.size==size}){"Night frames must have matching dimensions"}
        return IntArray(size).also{fuseInto(frames[0],frames[1],frames[2],frames[3],it)}
    }
    /** Allocation-free scanline fusion; rejects highest and lowest channel samples. */
    fun fuseInto(a:IntArray,b:IntArray,c:IntArray,d:IntArray,output:IntArray) {
        require(a.size==b.size&&b.size==c.size&&c.size==d.size&&d.size==output.size){
            "Night frames and output must have matching dimensions"
        }
        for(i in a.indices){
            val pa=a[i];val pb=b[i];val pc=c[i];val pd=d[i]
            val r=mean(pa ushr 16 and 255,pb ushr 16 and 255,pc ushr 16 and 255,pd ushr 16 and 255)
            val g=mean(pa ushr 8 and 255,pb ushr 8 and 255,pc ushr 8 and 255,pd ushr 8 and 255)
            val bl=mean(pa and 255,pb and 255,pc and 255,pd and 255)
            output[i]=(0xff shl 24) or (r shl 16) or (g shl 8) or bl
        }
    }
    private fun mean(a:Int,b:Int,c:Int,d:Int):Int{
        val low=minOf(a,b,c,d);val high=maxOf(a,b,c,d)
        return ((a+b+c+d-low-high)/2).coerceIn(0,255)
    }
}
