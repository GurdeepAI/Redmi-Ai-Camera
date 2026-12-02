package com.auravex.camera.camera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
class PortraitBlurMathTest{
 @Test fun zeroRadiusReturnsCopyWithoutChangingPixels(){
  val pixels=intArrayOf(0xff112233.toInt(),0xffaabbcc.toInt())
  val result=PortraitBlurMath.blur(pixels,2,1,0)
  assertEquals(pixels.toList(),result.toList())
  assert(pixels!==result)
 }
 @Test fun blurSoftensSharpBlackWhiteBoundary(){
  val source=intArrayOf(0xff000000.toInt(),0xff000000.toInt(),0xffffffff.toInt(),0xffffffff.toInt())
  val result=PortraitBlurMath.blur(source,4,1,1)
  assert(result[1] ushr 16 and 255 > 0)
  assert(result[2] ushr 16 and 255 < 255)
 }
 @Test fun validatesDimensionsAndParameters(){
  assertThrows(IllegalArgumentException::class.java){PortraitBlurMath.blur(intArrayOf(1),2,2,1)}
  assertThrows(IllegalArgumentException::class.java){PortraitBlurMath.blur(intArrayOf(1),1,1,-1)}
 }
}
