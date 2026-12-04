package com.auravex.camera.camera
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executor

/** Four-frame low-light temporal stack. Caller unbinds CameraX and restores preview in onComplete. */
object NightCapture {
    private const val FRAME_COUNT=4
    private const val TIMEOUT_MS=35_000L
    private const val MAX_OUTPUT_PIXELS=6_000_000L
    fun capture(context:Context,cameraId:String,onComplete:(Result<Uri>)->Unit,physicalCameraId:String?=null) {
        val app=context.applicationContext
        val worker=HandlerThread("AuravexNightCapture").apply{start()}
        val handler=Handler(worker.looper)
        val main=Handler(Looper.getMainLooper())
        val manager=app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val resolver=app.contentResolver
        val completed=AtomicBoolean(false)
        val frames=mutableListOf<ByteArray>()
        var camera:CameraDevice?=null
        var session:CameraCaptureSession?=null
        var reader:ImageReader?=null
        var frameIndex=0
        var pendingBytes:ByteArray?=null
        var pendingResult=false
        var iso=800
        var exposureNs=100_000_000L
        lateinit var timeout:Runnable
        lateinit var captureNext:(CameraCaptureSession,CameraDevice)->Unit
        fun finish(result:Result<Uri>) {
            if(!completed.compareAndSet(false,true)) return
            handler.removeCallbacks(timeout)
            runCatching{session?.close()}; runCatching{camera?.close()}; runCatching{reader?.close()}
            worker.quitSafely()
            main.post{onComplete(result)}
        }
        timeout=Runnable{finish(Result.failure(IllegalStateException("Night capture timed out")))}
        handler.postDelayed(timeout,TIMEOUT_MS)
        fun saveStack() {
            try {
                check(frames.size==FRAME_COUNT)
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(frames[0],0,frames[0].size,bounds)
                require(bounds.outWidth>0&&bounds.outHeight>0){"Invalid night JPEG"}
                var sample=1
                while((bounds.outWidth.toLong()/sample)*(bounds.outHeight.toLong()/sample)>MAX_OUTPUT_PIXELS) sample*=2
                val bitmaps=frames.map{bytes->
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{
                        inSampleSize=sample; inPreferredConfig=Bitmap.Config.ARGB_8888
                    })?:throw IllegalStateException("Could not decode night frame")
                }
                try {
                    val width=bitmaps[0].width; val height=bitmaps[0].height
                    require(bitmaps.all{it.width==width&&it.height==height}){"Night frames have different dimensions"}
                    val outputBitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                    val rows=Array(FRAME_COUNT){IntArray(width)}
                    val output=IntArray(width)
                    try {
                        for(y in 0 until height) {
                            bitmaps.forEachIndexed{i,b->b.getPixels(rows[i],0,width,0,y,width,1)}
                            NightStackMath.fuseInto(rows[0],rows[1],rows[2],rows[3],output)
                            outputBitmap.setPixels(output,0,width,0,y,width,1)
                        }
                        val stamp=SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(Date())
                        val values=ContentValues().apply{
                            put(MediaStore.MediaColumns.DISPLAY_NAME,"AURAVEX_NIGHT_$stamp.jpg")
                            put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg")
                            put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/AURAVEX")
                            put(MediaStore.Images.Media.IS_PENDING,1)
                        }
                        val uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)
                            ?:throw IllegalStateException("Could not create night media entry")
                        try {
                            val stream=resolver.openOutputStream(uri,"w")?:throw IllegalStateException("Could not open night output")
                            stream.use{check(outputBitmap.compress(Bitmap.CompressFormat.JPEG,94,it)){"Night JPEG encoding failed"}}
                            val publish=ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)}
                            check(resolver.update(uri,publish,null,null)>0){"Could not publish night JPEG"}
                            finish(Result.success(uri))
                        } catch(error:Throwable){resolver.delete(uri,null,null);throw error}
                    } finally{outputBitmap.recycle()}
                } finally{bitmaps.forEach{runCatching{it.recycle()}}}
            } catch(error:Throwable){finish(Result.failure(error))}
        }
        fun pairReady(active:CameraCaptureSession,device:CameraDevice) {
            if(completed.get()||!pendingResult||pendingBytes==null)return
            frames+=pendingBytes!!; pendingBytes=null; pendingResult=false; frameIndex++
            if(frameIndex==FRAME_COUNT)saveStack() else captureNext(active,device)
        }
        captureNext=next@{active,device->
            if(completed.get())return@next
            val index=frameIndex
            pendingBytes=null; pendingResult=false
            try {
                val request=device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply{
                    addTarget(reader!!.surface)
                    PhysicalCaptureRouting.setRequestKey(this,CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO,physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this,CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_OFF,physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this,CaptureRequest.SENSOR_EXPOSURE_TIME,exposureNs,physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this,CaptureRequest.SENSOR_SENSITIVITY,iso,physicalCameraId)
                    PhysicalCaptureRouting.setRequestKey(this,CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,physicalCameraId)
                    set(CaptureRequest.JPEG_QUALITY,95.toByte())
                }.build()
                active.capture(request,object:CameraCaptureSession.CaptureCallback(){
                    override fun onCaptureCompleted(s:CameraCaptureSession,r:CaptureRequest,result:TotalCaptureResult){
                        pendingResult=true; pairReady(active,device)
                    }
                    override fun onCaptureFailed(s:CameraCaptureSession,r:CaptureRequest,failure:CaptureFailure){
                        finish(Result.failure(IllegalStateException("Night frame ${index+1} failed: ${failure.reason}")))
                    }
                },handler)
            } catch(error:Throwable){finish(Result.failure(error))}
        }
        try {
            val c=PhysicalCaptureRouting.characteristics(manager,cameraId,physicalCameraId)
            val caps=c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?:intArrayOf()
            require(caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)){
                "Selected camera does not support manual sensor capture"
            }
            val isoRange=c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?:throw IllegalStateException("ISO range unavailable")
            val expRange=c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?:throw IllegalStateException("Exposure-time range unavailable")
            iso=800.coerceIn(isoRange.lower,isoRange.upper)
            exposureNs=100_000_000L.coerceIn(expRange.lower,expRange.upper)
            val map=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?:throw IllegalStateException("Camera output map unavailable")
            val sizes=map.getOutputSizes(ImageFormat.JPEG)?.filter{it.width>0&&it.height>0}?:emptyList()
            val jpeg=sizes.filter{it.width.toLong()*it.height<=16_000_000L}.maxByOrNull{it.width.toLong()*it.height}
                ?:sizes.minByOrNull{it.width.toLong()*it.height}?:throw IllegalStateException("JPEG output unavailable")
            reader=ImageReader.newInstance(jpeg.width,jpeg.height,ImageFormat.JPEG,2)
            reader!!.setOnImageAvailableListener({source->
                if(completed.get()){runCatching{source.acquireNextImage()?.close()};return@setOnImageAvailableListener}
                val image=runCatching{source.acquireNextImage()}.getOrNull()?:return@setOnImageAvailableListener
                try {
                    val buffer=image.planes[0].buffer
                    pendingBytes=ByteArray(buffer.remaining()).also{buffer.get(it)}
                    val active=session; val device=camera
                    if(active!=null&&device!=null)pairReady(active,device)
                } catch(error:Throwable){finish(Result.failure(error))}
                finally{image.close()}
            },handler)
            manager.openCamera(cameraId,object:CameraDevice.StateCallback(){
                override fun onOpened(opened:CameraDevice){
                    if(completed.get()){opened.close();return}; camera=opened
                    try {
                        PhysicalCaptureRouting.createSession(opened,reader!!.surface,physicalCameraId,Executor{command->handler.post(command)},handler,object:CameraCaptureSession.StateCallback(){
                            override fun onConfigured(configured:CameraCaptureSession){
                                if(completed.get()){configured.close();return};session=configured;captureNext(configured,opened)
                            }
                            override fun onConfigureFailed(failed:CameraCaptureSession){
                                finish(Result.failure(IllegalStateException("Night capture session configuration failed")))
                            }
                        })
                    } catch(error:Throwable){finish(Result.failure(error))}
                }
                override fun onDisconnected(disconnected:CameraDevice){
                    disconnected.close();finish(Result.failure(IllegalStateException("Camera disconnected during night capture")))
                }
                override fun onError(failed:CameraDevice,error:Int){
                    failed.close();finish(Result.failure(IllegalStateException("Camera2 open failed: $error")))
                }
            },handler)
        } catch(error:Throwable){finish(Result.failure(error))}
    }
}
