package com.auravex.camera.camera
import org.junit.Assert.assertEquals
import org.junit.Test
class PortraitBlendMathTest{
 @Test fun fullForegroundKeepsOriginal(){val p=0xff123456.toInt();assertEquals(p,PortraitBlendMath.blend(p,0xffabcdef.toInt(),1f))}
 @Test fun fullBackgroundUsesBlurredPixel(){val p=0xffabcdef.toInt();assertEquals(p,PortraitBlendMath.blend(0xff123456.toInt(),p,0f))}
 @Test fun halfConfidenceMixesChannels(){assertEquals(0xff7f7f7f.toInt(),PortraitBlendMath.blend(0xff000000.toInt(),0xffffffff.toInt(),0.5f))}
 @Test fun confidenceIsClamped(){val p=0xff123456.toInt();assertEquals(p,PortraitBlendMath.blend(p,0xffabcdef.toInt(),2f));assertEquals(0xffabcdef.toInt(),PortraitBlendMath.blend(p,0xffabcdef.toInt(),-1f))}
}
