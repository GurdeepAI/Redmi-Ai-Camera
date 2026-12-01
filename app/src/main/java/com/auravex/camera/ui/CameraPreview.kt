package com.auravex.camera.ui

import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.TimeUnit

@Composable
fun CameraPreview(
    controller: LifecycleCameraController,
    modifier: Modifier = Modifier,
    onFocusResult: (Boolean) -> Unit = {}
) {
    val previewRef = remember { mutableStateOf<PreviewView?>(null) }
    AndroidView(
        modifier = modifier.pointerInput(controller) {
            detectTapGestures { offset ->
                val preview = previewRef.value ?: return@detectTapGestures
                val point = preview.meteringPointFactory.createPoint(offset.x, offset.y)
                val action = FocusMeteringAction.Builder(point)
                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                    .build()
                val future = controller.cameraControl?.startFocusAndMetering(action)
                if (future != null) {
                    future.addListener({
                        val success = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                        onFocusResult(success)
                    }, ContextCompat.getMainExecutor(preview.context))
                }
            }
        },
        factory = { context ->
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                this.controller = controller
                previewRef.value = this
            }
        },
        update = {
            it.controller = controller
            previewRef.value = it
        }
    )
}
