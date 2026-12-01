package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import androidx.core.content.ContextCompat

fun capturePhoto(
    context: Context,
    controller: LifecycleCameraController,
    onPhotoSaved: (Uri) -> Unit
) {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "AURAVEX_${System.currentTimeMillis()}")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AURAVEX")
    }
    val output = ImageCapture.OutputFileOptions.Builder(
        context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ).build()
    controller.takePicture(output, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(result: ImageCapture.OutputFileResults) {
            val uri = result.savedUri
            if (uri != null) {
                Toast.makeText(context, "Photo saved to Pictures/AURAVEX", Toast.LENGTH_SHORT).show()
                onPhotoSaved(uri)
            } else {
                Toast.makeText(context, "Photo saved, but its review link is unavailable", Toast.LENGTH_LONG).show()
            }
        }
        override fun onError(exception: ImageCaptureException) {
            Toast.makeText(context, "Capture failed: ${exception.message ?: "camera error"}", Toast.LENGTH_LONG).show()
        }
    })
}
