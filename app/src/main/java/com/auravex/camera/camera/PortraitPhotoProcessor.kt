package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Offline portrait renderer. The original JPEG remains untouched. */
object PortraitPhotoProcessor {
    private const val MAX_PIXELS=3_500_000L
    private val executor=Executors.newSingleThreadExecutor()
    private val options=SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).enableRawSizeMask().build()

    fun process(context:Context,sourceUri:Uri,onComplete:(Result<Uri>)->Unit) {
        val app=context.applicationContext
        executor.execute {
            var decoded:Bitmap?=null
            var oriented:Bitmap?=null
            var blurred:Bitmap?=null
            var output:Bitmap?=null
            val segmenter:Segmenter=Segmentation.getClient(options)
            try {
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                app.contentResolver.openInputStream(sourceUri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                    ?:throw IllegalStateException("Could not open captured photo")
                require(bounds.outWidth>0&&bounds.outHeight>0){"Captured photo is invalid"}
                var sample=1
                while((bounds.outWidth.toLong()/sample)*(bounds.outHeight.toLong()/sample)>MAX_PIXELS)sample*=2
                decoded=app.contentResolver.openInputStream(sourceUri)?.use{stream->
                    BitmapFactory.decodeStream(stream,null,BitmapFactory.Options().apply{
                        inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888
                    })
                }?:throw IllegalStateException("Could not decode captured photo")
                oriented=orient(app,sourceUri,decoded!!)
                if(oriented!==decoded){decoded!!.recycle();decoded=null}
                val photo=oriented!!
                val mask=await(segmenter.process(InputImage.fromBitmap(photo,0)))
                val maskWidth=mask.width
                val maskHeight=mask.height
                val maskValues=mask.buffer.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
                require(maskWidth>0&&maskHeight>0&&maskValues.remaining()>=maskWidth*maskHeight){
                    "Portrait segmentation returned an invalid mask"
                }
                val smallWidth=(photo.width/8).coerceAtLeast(1)
                val smallHeight=(photo.height/8).coerceAtLeast(1)
                val tiny=Bitmap.createScaledBitmap(photo,smallWidth,smallHeight,true)
                val tinyPixels=IntArray(smallWidth*smallHeight)
                tiny.getPixels(tinyPixels,0,smallWidth,0,0,smallWidth,smallHeight)
                val softened=PortraitBlurMath.blur(tinyPixels,smallWidth,smallHeight,radius=5,passes=3)
                val softBitmap=Bitmap.createBitmap(softened,smallWidth,smallHeight,Bitmap.Config.ARGB_8888)
                blurred=Bitmap.createScaledBitmap(softBitmap,photo.width,photo.height,true)
                tiny.recycle()
                softBitmap.recycle()
                val fg=IntArray(photo.width*photo.height)
                val bg=IntArray(fg.size)
                photo.getPixels(fg,0,photo.width,0,0,photo.width,photo.height)
                blurred!!.getPixels(bg,0,photo.width,0,0,photo.width,photo.height)
                val confidence=FloatArray(maskWidth*maskHeight)
                maskValues.position(0);maskValues.get(confidence)
                for(y in 0 until photo.height){
                    val my=((y+0.5f)*maskHeight/photo.height-0.5f).coerceIn(0f,(maskHeight-1).toFloat())
                    val y0=my.toInt();val y1=(y0+1).coerceAtMost(maskHeight-1);val fy=my-y0
                    for(x in 0 until photo.width){
                        val mx=((x+0.5f)*maskWidth/photo.width-0.5f).coerceIn(0f,(maskWidth-1).toFloat())
                        val x0=mx.toInt();val x1=(x0+1).coerceAtMost(maskWidth-1);val fx=mx-x0
                        val top=confidence[y0*maskWidth+x0]*(1f-fx)+confidence[y0*maskWidth+x1]*fx
                        val bottom=confidence[y1*maskWidth+x0]*(1f-fx)+confidence[y1*maskWidth+x1]*fx
                        val raw=(top*(1f-fy)+bottom*fy).coerceIn(0f,1f)
                        val t=((raw-0.30f)/0.40f).coerceIn(0f,1f)
                        val alpha=t*t*(3f-2f*t)
                        val i=y*photo.width+x
                        fg[i]=PortraitBlendMath.blend(fg[i],bg[i],alpha)
                    }
                }
                output=Bitmap.createBitmap(photo.width,photo.height,Bitmap.Config.ARGB_8888)
                output!!.setPixels(fg,0,photo.width,0,0,photo.width,photo.height)
                val stamp=SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(Date())
                val values=ContentValues().apply{
                    put(MediaStore.MediaColumns.DISPLAY_NAME,"AURAVEX_PORTRAIT_$stamp.jpg")
                    put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/AURAVEX")
                    put(MediaStore.Images.Media.IS_PENDING,1)
                }
                val destination=app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)
                    ?:throw IllegalStateException("Could not create portrait photo entry")
                try{
                    val stream=app.contentResolver.openOutputStream(destination,"w")
                        ?:throw IllegalStateException("Could not open portrait photo output")
                    stream.use{check(output!!.compress(Bitmap.CompressFormat.JPEG,94,it)){"Portrait JPEG encoding failed"}}
                    val publish=ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)}
                    check(app.contentResolver.update(destination,publish,null,null)>0){"Could not publish portrait photo"}
                    android.os.Handler(android.os.Looper.getMainLooper()).post{onComplete(Result.success(destination))}
                }catch(error:Throwable){app.contentResolver.delete(destination,null,null);throw error}
            }catch(error:Throwable){
                android.os.Handler(android.os.Looper.getMainLooper()).post{onComplete(Result.failure(error))}
            }finally{
                runCatching{segmenter.close()};runCatching{decoded?.recycle()}
                runCatching{oriented?.recycle()};runCatching{blurred?.recycle()};runCatching{output?.recycle()}
            }
        }
    }

    private fun orient(context:Context,uri:Uri,bitmap:Bitmap):Bitmap{
        val value=context.contentResolver.openInputStream(uri)?.use{
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)
        }?:ExifInterface.ORIENTATION_NORMAL
        val matrix=Matrix().apply{
            when(value){
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL->setScale(-1f,1f)
                ExifInterface.ORIENTATION_ROTATE_180->setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL->setScale(1f,-1f)
                ExifInterface.ORIENTATION_TRANSPOSE->{setRotate(90f);postScale(-1f,1f)}
                ExifInterface.ORIENTATION_ROTATE_90->setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE->{setRotate(-90f);postScale(-1f,1f)}
                ExifInterface.ORIENTATION_ROTATE_270->setRotate(270f)
            }
        }
        return if(matrix.isIdentity)bitmap else Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
    }

    private fun <T> await(task:Task<T>):T{
        val latch=CountDownLatch(1)
        var value:T?=null
        var failure:Exception?=null
        task.addOnSuccessListener{value=it;latch.countDown()}.addOnFailureListener{failure=it;latch.countDown()}
        check(latch.await(30,TimeUnit.SECONDS)){"Portrait segmentation timed out"}
        failure?.let{throw it}
        @Suppress("UNCHECKED_CAST")
        return value as T
    }
}
