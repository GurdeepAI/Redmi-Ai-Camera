package com.auravex.camera.camera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
class NightStackMathTest {
 @Test fun identicalFramesRemainUnchanged(){
  val pixel=0xff406080.toInt()
  assertEquals(pixel,NightStackMath.fuse(List(4){intArrayOf(pixel)})[0])
 }
 @Test fun isolatedOutlierIsRejected(){
  val fused=NightStackMath.fuse(listOf(intArrayOf(0xff646464.toInt()),intArrayOf(0xff656565.toInt()),intArrayOf(0xff666666.toInt()),intArrayOf(0xffff0000.toInt())))[0]
  assertEquals(101,fused ushr 16 and 255);assertEquals(101,fused ushr 8 and 255);assertEquals(101,fused and 255)
 }
 @Test fun scanlineAndImagePathsMatch(){
  val frames=List(4){intArrayOf(0xff102030.toInt(),0xff8090a0.toInt())};val out=IntArray(2)
  NightStackMath.fuseInto(frames[0],frames[1],frames[2],frames[3],out)
  assertEquals(NightStackMath.fuse(frames).toList(),out.toList())
 }
 @Test fun rejectsWrongFrameCountAndDimensions(){
  assertThrows(IllegalArgumentException::class.java){NightStackMath.fuse(listOf(intArrayOf(0),intArrayOf(0),intArrayOf(0)))}
  assertThrows(IllegalArgumentException::class.java){NightStackMath.fuse(listOf(intArrayOf(0),intArrayOf(0),intArrayOf(0),intArrayOf(0,1)))}
 }
}
