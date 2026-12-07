package com.auravex.camera.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CameraCharacteristics
import android.net.Uri
import android.content.Intent
import android.content.ContentValues
import android.content.ContentUris
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import android.widget.ImageView
import android.graphics.Bitmap
import android.util.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.CameraController
import androidx.camera.view.video.AudioConfig
import androidx.core.content.ContextCompat
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.FallbackStrategy
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.auravex.camera.camera.CameraDeviceSummary
import com.auravex.camera.camera.ManualCameraControls
import com.auravex.camera.camera.capturePhoto
import com.auravex.camera.camera.RawDngCapture
import com.auravex.camera.camera.HdrCapture
import com.auravex.camera.camera.NightCapture
import com.auravex.camera.camera.PortraitPhotoProcessor
import com.auravex.camera.camera.GpuImageProcessor
import com.auravex.camera.camera.GpuImageSettings
import com.auravex.camera.camera.CubeLut
import com.auravex.camera.camera.AiPhotoAnalyzer
import com.auravex.camera.camera.AiPhotoAnalysis
import com.auravex.camera.camera.SceneEnhancementPolicy
import com.auravex.camera.camera.PhotoCropMath
import com.auravex.camera.camera.CameraLensPolicy
import com.auravex.camera.camera.PhysicalCameraCapture
import com.auravex.camera.camera.HdrBracketPolicy
import com.auravex.camera.camera.VideoCapturePolicy
import android.os.Handler
import android.os.Looper

private val Gold = Color(0xFFF2F2F2)
private val Screen = Color(0xFF050505)
private val Panel = Color(0xFF151515)

@Composable
fun AuravexApp(hasCameraPermission: Boolean, onRequestCameraPermission: () -> Unit, viewModel: CameraViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var mode by remember { mutableStateOf("PHOTO") }
    var videoStabilizationEnabled by remember { mutableStateOf(true) }
    var videoStabilizationSupported by remember { mutableStateOf<Boolean?>(null) }
    var audioEnabled by remember { mutableStateOf(false) }
    var audioPermissionGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioPermissionGranted = granted
        audioEnabled = granted
        viewModel.setControlStatus(if (granted) "Video microphone enabled" else "Microphone permission denied; recording remains silent")
    }
    var selectedPhysicalCameraId by remember { mutableStateOf<String?>(null) }
    var selectedCameraId by remember { mutableStateOf("") }
    var physicalPreviewPaused by remember { mutableStateOf(false) }
    val physicalPreviewActive = selectedPhysicalCameraId != null && mode == "PHOTO" && !physicalPreviewPaused
    val cameraXShouldBind = selectedPhysicalCameraId == null || mode != "PHOTO"
    val cameraController = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        }
    }
    DisposableEffect(hasCameraPermission, lifecycleOwner, cameraXShouldBind) {
        if (hasCameraPermission && cameraXShouldBind) cameraController.bindToLifecycle(lifecycleOwner)
        else cameraController.unbind()
        onDispose { cameraController.unbind() }
    }

    LaunchedEffect(videoStabilizationEnabled, mode, hasCameraPermission, cameraXShouldBind, selectedCameraId) {
        if (mode == "VIDEO" && hasCameraPermission && cameraXShouldBind) {
            videoStabilizationSupported = null
            runCatching {
                val cameraInfo = cameraController.cameraInfo
                val availableModes = cameraInfo?.let {
                    Camera2CameraInfo.from(it).getCameraCharacteristic(
                        CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES
                    )
                }
                val stabilizationSupported = availableModes?.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
                videoStabilizationSupported = stabilizationSupported
                val stabilizationOn = VideoCapturePolicy.stabilizationEnabled(videoStabilizationEnabled, availableModes)
                cameraController.cameraControl?.let { control ->
                    val options = CaptureRequestOptions.Builder()
                        .setCaptureRequestOption(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            if (stabilizationOn) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                            else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                        )
                        .build()
                    Camera2CameraControl.from(control).setCaptureRequestOptions(options)
                }
                if (videoStabilizationEnabled && !stabilizationOn) {
                    viewModel.setControlStatus("Video stabilisation is not supported by this camera")
                }
            }.onFailure {
                videoStabilizationSupported = false
                viewModel.setControlStatus("Video stabilisation unavailable")
            }
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cameras by viewModel.cameras.collectAsStateWithLifecycle()
    val controlStatus by viewModel.controlStatus.collectAsStateWithLifecycle()
    var showDiagnostics by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var selectedVideoQuality by remember { mutableStateOf("1080p") }
    var stillCapturePriority by remember { mutableStateOf("QUALITY") }
    var selectedPhotoResolution by remember { mutableStateOf("MAX") }
    var selectedVideoFps by remember { mutableStateOf(30) }
    var autoEnhanceAfterCapture by remember { mutableStateOf(false) }
    var capturePreset by remember { mutableStateOf("Natural") }
    var showGrid by remember { mutableStateOf(true) }
    var flashMode by remember { mutableStateOf(ImageCapture.FLASH_MODE_OFF) }
    var lastPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var lastPhotoIsRaw by remember { mutableStateOf(false) }
    var photoMimeType by remember { mutableStateOf("image/jpeg") }
    var showPhotoReview by remember { mutableStateOf(false) }
    var photoMetadata by remember { mutableStateOf("Reading photo metadata…") }
    var showGallery by remember { mutableStateOf(false) }
    var galleryUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var galleryVideoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var galleryTab by remember { mutableStateOf("PHOTOS") }
    var galleryLoading by remember { mutableStateOf(false) }
    var videoRecording by remember { mutableStateOf<Recording?>(null) }
    var videoRecordingStarted by remember { mutableStateOf(false) }
    var videoFinalizing by remember { mutableStateOf(false) }
    var rawCaptureInProgress by remember { mutableStateOf(false) }
    var hdrCaptureInProgress by remember { mutableStateOf(false) }
    var nightCaptureInProgress by remember { mutableStateOf(false) }
    var portraitCaptureInProgress by remember { mutableStateOf(false) }
    var gpuProcessingUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFilter by remember { mutableStateOf("Film") }
    var editSettings by remember { mutableStateOf(GpuImageSettings(exposure = 0f, contrast = 1f, saturation = 1f, sharpening = 0f, denoise = 0f)) }
    var cropSelection by remember { mutableStateOf("Original") }
    var customLut by remember { mutableStateOf<CubeLut?>(null) }
    var gradedPreview by remember { mutableStateOf<Bitmap?>(null) }
    var aiPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var aiAnalysis by remember { mutableStateOf<AiPhotoAnalysis?>(null) }
    var aiAnalysisForUri by remember { mutableStateOf<Uri?>(null) }
    var aiAnalyzing by remember { mutableStateOf(false) }

    LaunchedEffect(stillCapturePriority, hasCameraPermission, selectedCameraId) {
        if (hasCameraPermission) {
            cameraController.imageCaptureMode = if (stillCapturePriority == "QUALITY") {
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            } else {
                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            }
            viewModel.setControlStatus(
                if (stillCapturePriority == "QUALITY") "Still capture prioritises image quality"
                else "Still capture prioritises shutter speed"
            )
        }
    }

    // CameraX treats the requested size as a hint and falls back to a supported output.
    LaunchedEffect(selectedPhotoResolution, hasCameraPermission, selectedCameraId, selectedPhysicalCameraId) {
        if (hasCameraPermission && selectedPhysicalCameraId == null) {
            val selector = when (selectedPhotoResolution) {
                "12MP" -> ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(4000, 3000), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
                "8MP" -> ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(3264, 2448), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
                "4MP" -> ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(2304, 1728), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
                else -> null
            }
            runCatching {
                cameraController.setImageCaptureResolutionSelector(selector)
                viewModel.setControlStatus(if (selectedPhotoResolution == "MAX") "Photo resolution: highest available" else "Photo resolution target: $selectedPhotoResolution (device-supported size)")
            }.onFailure { viewModel.setControlStatus("Photo resolution change unavailable; using camera default") }
        }
    }
    var aiProcessingUri by remember { mutableStateOf<Uri?>(null) }
    val latestVideoRecording by rememberUpdatedState(videoRecording)

    // Back navigation is hierarchical: dismiss the topmost screen/panel first.
    // The camera view is the app's home screen; Back there finishes the activity.
    BackHandler(enabled = true) {
        when {
            showSettings -> showSettings = false
            showGallery -> showGallery = false
            showPhotoReview -> showPhotoReview = false
            showDiagnostics -> showDiagnostics = false
            videoRecording != null -> {
                videoFinalizing = true
                viewModel.setControlStatus("Stopping video before leaving recording mode…")
                videoRecording?.stop()
            }
            mode != "PHOTO" -> {
                mode = "PHOTO"
                if (settings.manualMode) viewModel.setManual(false)
            }
            selectedPhysicalCameraId != null -> {
                selectedPhysicalCameraId = null
                physicalPreviewPaused = false
            }
            else -> (context as? android.app.Activity)?.finish()
        }
    }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { CubeLut.parse(it, uri.lastPathSegment ?: "Imported LUT") }
                            ?: error("Unable to open selected LUT")
                    }
                }
                result.onSuccess { imported ->
                    customLut = imported
                    selectedFilter = "Custom"
                    Toast.makeText(context, "Imported ${imported.title}", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Toast.makeText(context, "LUT import failed: ${error.message ?: "invalid .cube file"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    DisposableEffect(cameraController) {
        onDispose { latestVideoRecording?.stop() }
    }

    LaunchedEffect(showGallery) {
        if (showGallery) {
            galleryLoading = true
            val media = withContext(Dispatchers.IO) {
                val photos = runCatching {
                    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val result = mutableListOf<Uri>()
                    context.contentResolver.query(
                        collection,
                        arrayOf(MediaStore.Images.Media._ID),
                        "${MediaStore.Images.Media.RELATIVE_PATH} = ?",
                        arrayOf("Pictures/AURAVEX/"),
                        "${MediaStore.Images.Media.DATE_ADDED} DESC"
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                        while (cursor.moveToNext()) result += ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                    }
                    result
                }.getOrDefault(emptyList())
                val videos = runCatching {
                    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    val result = mutableListOf<Uri>()
                    context.contentResolver.query(
                        collection,
                        arrayOf(MediaStore.Video.Media._ID),
                        "${MediaStore.Video.Media.RELATIVE_PATH} = ?",
                        arrayOf("Movies/AURAVEX/"),
                        "${MediaStore.Video.Media.DATE_ADDED} DESC"
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                        while (cursor.moveToNext()) result += ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                    }
                    result
                }.getOrDefault(emptyList())
                photos to videos
            }
            galleryUris = media.first
            galleryVideoUris = media.second
            galleryLoading = false
        }
    }

    LaunchedEffect(showPhotoReview, lastPhotoUri, lastPhotoIsRaw) {
        val uri = lastPhotoUri
        if (showPhotoReview && uri != null) {
            photoMetadata = withContext(Dispatchers.IO) {
                val mediaFields = runCatching {
                    val projection = arrayOf(
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.DATE_ADDED,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.WIDTH,
                        MediaStore.MediaColumns.HEIGHT
                    )
                    context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                        if (!cursor.moveToFirst()) emptyList()
                        else {
                            fun value(column: String): String? {
                                val index = cursor.getColumnIndex(column)
                                if (index < 0 || cursor.isNull(index)) return null
                                return cursor.getString(index)?.takeIf { it.isNotBlank() }
                            }
                            val dimensions = listOfNotNull(value(MediaStore.MediaColumns.WIDTH), value(MediaStore.MediaColumns.HEIGHT))
                                .takeIf { it.size == 2 }?.joinToString(" × ")
                            listOf(
                                "File" to value(MediaStore.MediaColumns.DISPLAY_NAME),
                                "Size" to value(MediaStore.MediaColumns.SIZE)?.toLongOrNull()?.let { bytes ->
                                    if (bytes >= 1_048_576) String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
                                    else String.format(Locale.US, "%.1f KB", bytes / 1024.0)
                                },
                                "Dimensions" to dimensions,
                                "Format" to value(MediaStore.MediaColumns.MIME_TYPE),
                                "Added" to value(MediaStore.MediaColumns.DATE_ADDED)?.toLongOrNull()?.let {
                                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it * 1000L))
                                }
                            ).filter { !it.second.isNullOrBlank() }
                        }
                    } ?: emptyList()
                }.getOrDefault(emptyList())
                val exifFields = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val exif = ExifInterface(stream)
                        listOf(
                            "Captured" to exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                            "Camera" to listOfNotNull(
                                exif.getAttribute(ExifInterface.TAG_MAKE)?.takeIf { it.isNotBlank() },
                                exif.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() }
                            ).joinToString(" ").ifBlank { null },
                            "ISO" to exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                            "Exposure" to exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" },
                            "Focal length" to exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { "${it}mm" }
                        ).filter { !it.second.isNullOrBlank() }
                    }.orEmpty()
                }.getOrDefault(emptyList())
                val allFields = exifFields + mediaFields.filterNot { field ->
                    exifFields.any { it.first == field.first }
                }
                when {
                    allFields.isNotEmpty() -> allFields.joinToString("   •   ") { "${it.first}: ${it.second}" }
                    lastPhotoIsRaw -> "RAW/DNG file saved. Embedded metadata is not exposed by this Android version."
                    else -> "No photo metadata is available."
                }
            }
        }
    }

    LaunchedEffect(showPhotoReview, lastPhotoUri, lastPhotoIsRaw, selectedFilter, customLut, aiAnalysisForUri, editSettings, cropSelection) {
        val source = lastPhotoUri
        if (showPhotoReview && source != null && !lastPhotoIsRaw && (selectedFilter != "Original" || editSettings != GpuImageSettings(0f, 1f, 1f, 0f, 0f) || cropSelection != "Original") && aiAnalysisForUri != source) {
            val lut = if (selectedFilter == "Custom") customLut else CubeLut.preset(selectedFilter)
            val preview = withContext(Dispatchers.IO) {
                runCatching { GpuImageProcessor.renderPreview(context, source, lut, editSettings, PhotoCropMath.aspectFor(cropSelection)) }.getOrNull()
            }
            gradedPreview?.takeIf { it !== preview }?.recycle()
            gradedPreview = preview
        } else {
            gradedPreview?.recycle()
            gradedPreview = null
        }
    }

    LaunchedEffect(showPhotoReview, lastPhotoUri, lastPhotoIsRaw, aiAnalysis, aiAnalysisForUri, cropSelection) {
        val source = lastPhotoUri
        val analysis = aiAnalysis
        if (showPhotoReview && source != null && !lastPhotoIsRaw && analysis != null && aiAnalysisForUri == source) {
            val preview = withContext(Dispatchers.IO) {
                runCatching { GpuImageProcessor.renderPreview(context, source, null, SceneEnhancementPolicy.settings(analysis.scene), PhotoCropMath.aspectFor(cropSelection)) }.getOrNull()
            }
            aiPreviewBitmap?.takeIf { it !== preview }?.recycle()
            aiPreviewBitmap = preview
        } else {
            aiPreviewBitmap?.recycle()
            aiPreviewBitmap = null
        }
    }

    LaunchedEffect(aiProcessingUri) {
        val sourceUri = aiProcessingUri
        val analysis = aiAnalysis?.takeIf { aiAnalysisForUri == sourceUri }
        if (sourceUri != null && analysis != null) {
            viewModel.setControlStatus("Applying on-device AI scene enhancement…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    GpuImageProcessor.processAndSave(context, sourceUri,
                        settings = SceneEnhancementPolicy.settings(analysis.scene), lut = null, cropAspect = PhotoCropMath.aspectFor(cropSelection))
                }
            }
            aiProcessingUri = null
            result.onSuccess { outputUri ->
                aiAnalysis = null
                aiAnalysisForUri = null
                aiPreviewBitmap?.recycle()
                aiPreviewBitmap = null
                gradedPreview?.recycle()
                gradedPreview = null
                selectedFilter = "Original"
                editSettings = GpuImageSettings(0f, 1f, 1f, 0f, 0f)
                cropSelection = "Original"
                lastPhotoUri = outputUri
                lastPhotoIsRaw = false
                photoMimeType = "image/jpeg"
                viewModel.setControlStatus("AI-enhanced JPEG saved separately; source preserved")
                Toast.makeText(context, "AI-enhanced photo saved", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                viewModel.setControlStatus("AI enhancement failed: ${error.message ?: "processing unavailable"}")
                Toast.makeText(context, "AI enhancement failed; original preserved", Toast.LENGTH_LONG).show()
            }
        } else if (sourceUri != null) {
            aiProcessingUri = null
        }
    }

    LaunchedEffect(gpuProcessingUri) {
        val sourceUri = gpuProcessingUri
        if (sourceUri != null) {
            viewModel.setControlStatus("Rendering GPU image enhancement…")
            val result = withContext(Dispatchers.IO) {
                runCatching { GpuImageProcessor.processAndSave(context, sourceUri, settings = editSettings, lut = if (selectedFilter == "Custom") customLut else if (selectedFilter == "Original") null else CubeLut.preset(selectedFilter), cropAspect = PhotoCropMath.aspectFor(cropSelection)) }
            }
            gpuProcessingUri = null
            result.onSuccess { outputUri ->
                selectedFilter = "Original"
                editSettings = GpuImageSettings(0f, 1f, 1f, 0f, 0f)
                cropSelection = "Original"
                gradedPreview?.recycle()
                gradedPreview = null
                lastPhotoUri = outputUri
                lastPhotoIsRaw = false
                photoMimeType = "image/jpeg"
                viewModel.setControlStatus("GPU-processed JPEG saved separately; source preserved")
                Toast.makeText(context, "GPU-enhanced photo saved", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                viewModel.setControlStatus("GPU processing failed: ${error.message ?: "GPU unavailable"}")
                Toast.makeText(context, "GPU processing failed; original preserved", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission) viewModel.discoverCameras()
    }

    val backCamera = cameras.firstOrNull { it.facing == "Back" }
    val selectableLenses = remember(cameras) { CameraLensPolicy.options(cameras) }
    LaunchedEffect(cameras) {
        if (selectedCameraId.isBlank()) selectedCameraId = backCamera?.id ?: cameras.firstOrNull()?.id.orEmpty()
    }
    LaunchedEffect(selectedCameraId, hasCameraPermission) {
        if (!hasCameraPermission || selectedCameraId.isBlank()) return@LaunchedEffect
        val selector = CameraSelector.Builder()
            .addCameraFilter { cameraInfos ->
                cameraInfos.filter { info ->
                    runCatching { Camera2CameraInfo.from(info).cameraId == selectedCameraId }.getOrDefault(false)
                }
            }
            .build()
        runCatching { cameraController.cameraSelector = selector }
            .onFailure { viewModel.setControlStatus("Selected camera is unavailable: ${it.message ?: "binding error"}") }
    }
    LaunchedEffect(mode, hasCameraPermission) {
        if (hasCameraPermission) {
            // Video-only capture avoids reducing the still-photo resolution.
            val useCases = if (mode == "VIDEO") {
                CameraController.VIDEO_CAPTURE
            } else {
                CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS
            }
            runCatching { cameraController.setEnabledUseCases(useCases) }
                .onFailure { viewModel.setControlStatus("Could not configure ${mode.lowercase()} camera: ${it.message ?: "unsupported use case"}") }
        }
    }

    val activeCamera = cameras.firstOrNull { it.id == selectedCameraId } ?: backCamera
    val alternateCamera = cameras.firstOrNull { it.facing != activeCamera?.facing && it.facing in listOf("Back", "Front") }
    val manualSensorSupported = activeCamera?.let { it.manualSensor && it.isoRange != null && it.exposureRangeNs != null } == true
    val manualWbSupported = activeCamera?.manualPostProcessing == true
    val manualFocusSupported = (activeCamera?.minimumFocusDistanceDiopters ?: 0f) > 0f
    val minimumFocusDistance = activeCamera?.minimumFocusDistanceDiopters ?: 0f
    val maxZoom = activeCamera?.maxDigitalZoom?.coerceAtLeast(1f) ?: 1f
    val isoRange = activeCamera?.isoRange ?: (50..3200)
    val exposureRange = activeCamera?.exposureRangeNs ?: (100_000L..500_000_000L)
    val selectedStillCharacteristics = remember(selectedCameraId, selectedPhysicalCameraId) {
        runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            if (selectedPhysicalCameraId == null) manager.getCameraCharacteristics(selectedCameraId)
            else {
                val logical = manager.getCameraCharacteristics(selectedCameraId)
                require(selectedPhysicalCameraId in logical.physicalCameraIds)
                manager.getCameraCharacteristics(selectedPhysicalCameraId!!)
            }
        }.getOrNull()
    }
    val selectedStillCapabilities = selectedStillCharacteristics?.get(
        android.hardware.camera2.CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
    ) ?: intArrayOf()
    val selectedStillMap = selectedStillCharacteristics?.get(
        android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
    )
    val selectedStillRawSupported = selectedStillCapabilities.contains(
        android.hardware.camera2.CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW
    ) && !selectedStillMap?.getOutputSizes(android.graphics.ImageFormat.RAW_SENSOR).isNullOrEmpty()
    val selectedStillManualSensorSupported = selectedStillCapabilities.contains(
        android.hardware.camera2.CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
    ) && selectedStillCharacteristics?.get(android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) != null
        && selectedStillCharacteristics.get(android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE) != null
    val exposureCompRange = selectedStillCharacteristics?.get(
        android.hardware.camera2.CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE
    )?.let { it.lower..it.upper } ?: (0..0)
    val exposureCompStep = selectedStillCharacteristics?.get(
        android.hardware.camera2.CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP
    )?.let { if (it.denominator != 0) it.numerator.toFloat() / it.denominator else 0f } ?: 0f
    val hdrBracket = HdrBracketPolicy.create(exposureCompRange, exposureCompStep)
    val resetCameraControls = {
        viewModel.resetCameraSettings()
        viewModel.setManual(false)
        mode = "PHOTO"
        flashMode = ImageCapture.FLASH_MODE_OFF
        cameraController.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
        runCatching { cameraController.cameraControl?.setZoomRatio(1f) }
        runCatching { cameraController.cameraControl?.setExposureCompensationIndex(0) }
        viewModel.setControlStatus("Camera settings reset to automatic defaults")
    }

    LaunchedEffect(
        hasCameraPermission, settings.manualMode, settings.iso, settings.exposureTimeNs,
        settings.whiteBalanceKelvin, settings.manualFocusEnabled, settings.focusDistanceDiopters,
        manualSensorSupported, manualWbSupported, manualFocusSupported
    ) {
        if (!hasCameraPermission || (selectedPhysicalCameraId != null && mode == "PHOTO")) return@LaunchedEffect

        // CameraX binds asynchronously. Wait for its CameraControl before submitting
        // the first request; otherwise an early slider update can be silently dropped.
        val cameraReady = withTimeoutOrNull(5_000L) {
            while (cameraController.cameraControl == null) delay(50L)
            true
        } ?: false
        if (!cameraReady) return@LaunchedEffect

        if (settings.manualMode) {
            viewModel.setControlStatus("Applying manual camera settings…")
            val queued = ManualCameraControls.apply(
                controller = cameraController,
                iso = settings.iso.coerceIn(isoRange.first, isoRange.last),
                exposureTimeNs = settings.exposureTimeNs.coerceIn(exposureRange.first, exposureRange.last),
                whiteBalanceKelvin = settings.whiteBalanceKelvin,
                manualExposure = manualSensorSupported,
                manualWhiteBalance = manualWbSupported,
                manualFocus = settings.manualFocusEnabled && manualFocusSupported,
                focusDistanceDiopters = settings.focusDistanceDiopters.coerceIn(0f, minimumFocusDistance),
                onResult = { applied ->
                    viewModel.setControlStatus(
                        if (applied) "Manual settings accepted by camera" else "Camera rejected manual settings — using automatic controls"
                    )
                }
            )
                    if (!queued) viewModel.setControlStatus("Camera controls are not ready")
        } else {
            viewModel.setControlStatus("Restoring automatic exposure and white balance…")
            val queued = ManualCameraControls.reset(cameraController) { applied ->
                viewModel.setControlStatus(
                    if (applied) "Automatic exposure and white balance active" else "Could not restore automatic camera controls"
                )
            }
            if (!queued) viewModel.setControlStatus("Camera controls are not ready")
        }
    }

    Scaffold(containerColor = Screen) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // All navigation and settings controls remain outside the live camera preview.
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("AURAVEX", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Gold)
                    Text("PRO CAMERA", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Default.Settings, contentDescription = "Open camera settings", tint = Color.White)
                }
                IconButton(onClick = { showDiagnostics = !showDiagnostics }) {
                    Icon(Icons.Default.Tune, contentDescription = "Camera information", tint = Color.White)
                }
                IconButton(onClick = {
                    val enable = !settings.manualMode
                    viewModel.setManual(enable)
                    mode = if (enable) "PRO" else "PHOTO"
                }) {
                    Icon(Icons.Default.Tune, contentDescription = "Toggle manual controls", tint = if (settings.manualMode) Gold else Color.White)
                }
            }

            // Clean viewfinder: deliberately no chips, labels, buttons or floating panels.
            Box(
                Modifier.fillMaxWidth().weight(1f).background(Color.Black, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    if (selectedPhysicalCameraId != null && mode == "PHOTO") {
                        if (physicalPreviewPaused) {
                            Text("CAPTURING FROM SELECTED SENSOR…", color = Gold)
                        } else {
                            PhysicalCameraPreview(
                                logicalCameraId = selectedCameraId,
                                physicalCameraId = selectedPhysicalCameraId!!,
                                modifier = Modifier.fillMaxSize(),
                                onError = { message ->
                                    selectedPhysicalCameraId = null
                                    viewModel.setControlStatus("$message — returned to standard camera preview")
                                    Toast.makeText(context, "Physical preview unavailable; using standard camera", Toast.LENGTH_LONG).show()
                                }
                            )
                        }
                    } else {
                        CameraPreview(cameraController, Modifier.fillMaxSize()) { focused ->
                            Toast.makeText(context, if (focused) "Focus locked" else "Focus request sent", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().background(Panel, RoundedCornerShape(18.dp)).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.CameraAlt, null, tint = Gold, modifier = Modifier.size(42.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("CAMERA ACCESS REQUIRED", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Allow camera access to start the live viewfinder.", color = Color.LightGray)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRequestCameraPermission) { Text("Grant camera access") }
                    }
                }
            }

            // Bottom control deck is scrollable on smaller displays and never covers the viewfinder.
            Column(
                Modifier.fillMaxWidth().heightIn(max = 365.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showDiagnostics) {
                    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("CAMERA CAPABILITIES", color = Gold, fontWeight = FontWeight.Bold)
                            if (cameras.isEmpty()) Text("Reading camera capabilities…", color = Color.White)
                            cameras.forEach { CameraSummary(it) }
                        }
                    }
                }

                if (selectableLenses.size > 1 || selectableLenses.any { it.physicalIds.isNotEmpty() }) {
                    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("AVAILABLE CAMERA MODULES", color = Gold, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                selectableLenses.forEach { lens ->
                                    FilterChip(
                                        selected = selectedCameraId == lens.cameraId,
                                        onClick = {
                                            if (selectedCameraId != lens.cameraId && videoRecording == null) {
                                                selectedCameraId = lens.cameraId
                                                selectedPhysicalCameraId = null
                                                resetCameraControls()
                                                viewModel.setControlStatus("Switching to ${lens.label} camera (${lens.cameraId})…")
                                            }
                                        },
                                        enabled = videoRecording == null,
                                        label = { Text("${lens.label} • ${CameraLensPolicy.focalLabel(lens.focalLengthMm)}") }
                                    )
                                }
                            }
                            val physicalIds = selectableLenses.firstOrNull { it.cameraId == selectedCameraId }?.physicalIds.orEmpty()
                            if (physicalIds.isNotEmpty()) {
                                Text("DIRECT PHYSICAL SENSOR CAPTURE", color = Gold, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = selectedPhysicalCameraId == null, onClick = { selectedPhysicalCameraId = null }, label = { Text("Automatic") })
                                    physicalIds.forEachIndexed { index, physicalId ->
                                        FilterChip(selected = selectedPhysicalCameraId == physicalId, onClick = { selectedPhysicalCameraId = physicalId }, label = { Text("Sensor " + (index + 1) + " • " + physicalId) })
                                    }
                                }
                                Text(
                                    if (selectedPhysicalCameraId == null) "Automatic uses the normal CameraX path. Choose a sensor to capture a still JPEG through Camera2 physical output routing. The live preview remains the logical camera preview."
                                    else "Selected sensor preview and PHOTO JPEG use Camera2 physical-output routing. RAW, HDR, Night, Portrait and Video continue to use the standard logical-camera path.",
                                    color = Color(0xFFFFCC80), style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    Metric("ISO", if (settings.manualMode && manualSensorSupported) settings.iso.toString() else "AUTO")
                    Metric("SHUTTER", if (settings.manualMode && manualSensorSupported) shutterLabel(settings.exposureTimeNs) else "AUTO")
                    Metric("WHITE BALANCE", if (settings.manualMode && manualWbSupported) "${settings.whiteBalanceKelvin}K" else "AUTO")
                    Metric("ZOOM", String.format("%.1fx", settings.zoom))
                }

                Text(
                    controlStatus,
                    color = if (controlStatus.contains("rejected") || controlStatus.contains("Could not")) Color(0xFFFFCC80) else Color.LightGray,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.fillMaxWidth()
                )

                if (settings.manualMode) {
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("MANUAL EXPOSURE", color = Gold, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            if (!manualSensorSupported) {
                                Text("This camera does not advertise manual sensor support. ISO and shutter remain automatic.", color = Color(0xFFFFCC80), style = MaterialTheme.typography.bodySmall)
                            }
                            SliderRow(
                                "ISO", settings.iso.toFloat(), isoRange.first.toFloat(), isoRange.last.toFloat(),
                                enabled = manualSensorSupported
                            ) { viewModel.updateIso(it.toInt()) }
                            SliderRow(
                                "SHUTTER", settings.exposureTimeNs.toFloat(),
                                exposureRange.first.toFloat(), exposureRange.last.toFloat(),
                                enabled = manualSensorSupported,
                                valueLabel = { shutterLabel(it.toLong()) }
                            ) { viewModel.updateExposure(it.toLong()) }
                            HorizontalDivider(color = Color.DarkGray)
                            Text("WHITE BALANCE", color = Gold, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            if (!manualWbSupported) {
                                Text("Manual white balance is not advertised by this camera. Auto white balance remains active.", color = Color(0xFFFFCC80), style = MaterialTheme.typography.bodySmall)
                            }
                            SliderRow(
                                "COLOUR TEMPERATURE", settings.whiteBalanceKelvin.toFloat(), 2000f, 10000f,
                                enabled = manualWbSupported,
                                valueLabel = { "${it.toInt()} K" }
                            ) { viewModel.updateWhiteBalance(it.toInt()) }
                            HorizontalDivider(color = Color.DarkGray)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("MANUAL FOCUS", color = Gold, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (manualFocusSupported) "0 = infinity • higher values focus closer" else "Manual focus distance is not supported by this camera",
                                        color = Color.LightGray,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                TextButton(
                                    enabled = manualFocusSupported,
                                    onClick = { viewModel.setManualFocus(!settings.manualFocusEnabled) }
                                ) {
                                    Text(if (settings.manualFocusEnabled) "MF ON" else "AF", color = if (settings.manualFocusEnabled) Gold else Color.LightGray)
                                }
                            }
                            if (settings.manualFocusEnabled && manualFocusSupported) {
                                SliderRow(
                                    "FOCUS DISTANCE", settings.focusDistanceDiopters, 0f, minimumFocusDistance,
                                    enabled = true,
                                    valueLabel = { String.format("%.2f D", it) }
                                ) { viewModel.updateFocusDistance(it, minimumFocusDistance) }
                            }
                        }
                    }
                }

                if (exposureCompRange.first != exposureCompRange.last && exposureCompStep > 0f) {
                    SliderRow(
                        "EXPOSURE COMPENSATION",
                        settings.exposureCompensationIndex.toFloat(),
                        exposureCompRange.first.toFloat(),
                        exposureCompRange.last.toFloat(),
                        enabled = !settings.manualMode,
                        valueLabel = { String.format("%+.1f EV", it * exposureCompStep) }
                    ) { index ->
                        val rounded = index.toInt().coerceIn(exposureCompRange.first, exposureCompRange.last)
                        viewModel.updateExposureCompensation(rounded, exposureCompRange.first, exposureCompRange.last)
                        runCatching { cameraController.cameraControl?.setExposureCompensationIndex(rounded) }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("DIGITAL ZOOM", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                    Text(String.format("%.1fx / %.1fx", settings.zoom, maxZoom), color = Gold, style = MaterialTheme.typography.labelSmall)
                }
                Slider(
                    value = settings.zoom.coerceIn(1f, maxZoom),
                    onValueChange = { ratio ->
                        viewModel.updateZoom(ratio, maxZoom)
                        runCatching { cameraController.cameraControl?.setZoomRatio(ratio) }
                    },
                    valueRange = 1f..maxZoom,
                    enabled = hasCameraPermission && maxZoom > 1f
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = alternateCamera != null,
                        onClick = {
                            alternateCamera?.let { next ->
                                selectedCameraId = next.id
                                resetCameraControls()
                                viewModel.setControlStatus("Switching to ${next.facing.lowercase()} camera…")
                            }
                        }
                    ) {
                        Text(
                            if (alternateCamera == null) "CAMERA UNAVAILABLE" else "SWITCH TO ${alternateCamera.facing.uppercase()}",
                            color = if (alternateCamera == null) Color.Gray else Gold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("PHOTO", "PORTRAIT", "PRO", "VIDEO").forEach { item ->
                        TextButton(enabled = videoRecording == null, onClick = {
                            mode = item
                            runCatching {
                                cameraController.setEnabledUseCases(
                                    if (item == "VIDEO") CameraController.VIDEO_CAPTURE
                                    else CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS
                                )
                            }.onFailure {
                                viewModel.setControlStatus("Could not switch camera mode")
                            }
                            viewModel.setManual(item == "PRO")
                            if (item == "PORTRAIT") viewModel.setControlStatus("Portrait mode uses on-device subject segmentation after capture")
                            if (item == "VIDEO") viewModel.setControlStatus("Video ready • stabilisation setting available • microphone optional")
                        }, contentPadding = PaddingValues(horizontal = 5.dp)) {
                            Text(item, color = if (mode == item) Gold else Color.LightGray, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    }
                }


                if (mode == "VIDEO") {
                    LaunchedEffect(selectedVideoQuality) {
                        val quality = when (selectedVideoQuality) { "4K" -> Quality.UHD; "720p" -> Quality.HD; else -> Quality.FHD }
                        runCatching { cameraController.videoCaptureQualitySelector = QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)) }
                            .onFailure { viewModel.setControlStatus("Video quality change failed: ${it.message ?: "unsupported quality"}") }
                    }
                    LaunchedEffect(selectedVideoFps, mode, selectedCameraId) {
                        if (mode == "VIDEO") runCatching {
                            val info = cameraController.cameraInfo ?: return@runCatching
                            val ranges = Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                            val chosen = ranges?.firstOrNull { it.lower == selectedVideoFps && it.upper == selectedVideoFps }
                            if (chosen != null) {
                                cameraController.cameraControl?.let { control ->
                                    val options = CaptureRequestOptions.Builder().setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosen).build()
                                    Camera2CameraControl.from(control).setCaptureRequestOptions(options)
                                }
                                viewModel.setControlStatus("Target ${selectedVideoFps} fps requested; actual encoder output depends on camera support")
                            } else viewModel.setControlStatus("${selectedVideoFps} fps is not advertised by this camera; automatic frame rate will be used")
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("VIDEO QUALITY", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("4K", "1080p", "720p").forEach { quality -> FilterChip(selected = selectedVideoQuality == quality, onClick = { selectedVideoQuality = quality }, enabled = videoRecording == null, label = { Text(quality) }) }
                        }
                        Text("TARGET FRAME RATE", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(30, 60).forEach { fps -> FilterChip(selected = selectedVideoFps == fps, onClick = { selectedVideoFps = fps }, enabled = videoRecording == null, label = { Text("${fps} FPS") }) }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            enabled = videoRecording == null && videoStabilizationSupported != false,
                            onClick = {
                                videoStabilizationEnabled = !videoStabilizationEnabled
                                viewModel.setControlStatus(if (videoStabilizationEnabled) "Video stabilisation enabled" else "Video stabilisation disabled")
                            }
                        ) {
                            Text(
                                when (videoStabilizationSupported) {
                                    false -> "STABILISATION N/A"
                                    null -> "CHECKING STABILISATION…"
                                    true -> if (videoStabilizationEnabled) "STABILISATION ON" else "STABILISATION OFF"
                                },
                                color = if (videoStabilizationSupported == true && videoStabilizationEnabled) Gold else Color.LightGray
                            )
                        }
                        TextButton(
                            enabled = videoRecording == null,
                            onClick = {
                                if (audioEnabled) {
                                    audioEnabled = false
                                    viewModel.setControlStatus("Video microphone disabled; next recording will be silent")
                                } else if (audioPermissionGranted) {
                                    audioEnabled = true
                                    viewModel.setControlStatus("Video microphone enabled")
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Text(if (audioEnabled) "MIC ON" else "MIC OFF", color = if (audioEnabled) Gold else Color.LightGray)
                        }
                    }
                }

                val flashAvailable = cameraController.cameraInfo?.hasFlashUnit() == true
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = flashAvailable && mode != "VIDEO" && !rawCaptureInProgress,
                        onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                            cameraController.imageCaptureFlashMode = flashMode
                        }
                    ) {
                        val flashLabel = when (flashMode) {
                            ImageCapture.FLASH_MODE_AUTO -> "FLASH AUTO"
                            ImageCapture.FLASH_MODE_ON -> "FLASH ON"
                            else -> "FLASH OFF"
                        }
                        Text(if (flashAvailable) flashLabel else "FLASH UNAVAILABLE", color = if (flashAvailable) Gold else Color.Gray)
                    }
                    if (mode == "PHOTO" && selectedStillManualSensorSupported) {
                        TextButton(
                            enabled = hasCameraPermission && !nightCaptureInProgress && !hdrCaptureInProgress && !rawCaptureInProgress && videoRecording == null,
                            onClick = {
                                nightCaptureInProgress = true
                                viewModel.setManual(false)
                                viewModel.setControlStatus("Capturing four low-light frames…")
                                physicalPreviewPaused = selectedPhysicalCameraId != null
                                cameraController.unbind()
                                NightCapture.capture(context, selectedCameraId, onComplete = { result ->
                                    val previewRestored = if (selectedPhysicalCameraId != null) true else runCatching { cameraController.bindToLifecycle(lifecycleOwner) }.isSuccess ||
                                        runCatching { cameraController.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA; cameraController.bindToLifecycle(lifecycleOwner) }.isSuccess
                                    nightCaptureInProgress = false
                                    physicalPreviewPaused = false
                                    result.onSuccess { uri ->
                                        viewModel.setControlStatus(if (previewRestored) "Night JPEG saved to Pictures/AURAVEX" else "Night photo saved; preview restart failed")
                                        lastPhotoUri = uri
                                        lastPhotoIsRaw = false
                                        photoMimeType = "image/jpeg"
                                        showPhotoReview = true
                                        Toast.makeText(context, "Night photo saved", Toast.LENGTH_LONG).show()
                                    }.onFailure { error ->
                                        viewModel.setControlStatus("Night capture failed: " + (error.message ?: "camera error"))
                                        Toast.makeText(context, "Night capture failed", Toast.LENGTH_LONG).show()
                                    }
                                }, physicalCameraId = selectedPhysicalCameraId)
                            }
                        ) { Text(if (nightCaptureInProgress) "CAPTURING NIGHT…" else "NIGHT 4-FRAME", color = Gold) }
                    }
                    if (mode == "PHOTO" && hdrBracket != null) {
                        TextButton(
                            enabled = hasCameraPermission && !hdrCaptureInProgress && !rawCaptureInProgress && videoRecording == null,
                            onClick = {
                                hdrCaptureInProgress = true
                                viewModel.setManual(false)
                                viewModel.setControlStatus("Capturing three HDR exposure brackets…")
                                physicalPreviewPaused = selectedPhysicalCameraId != null
                                cameraController.unbind()
                                HdrCapture.capture(context, selectedCameraId, hdrBracket.asList(), onComplete = { result ->
                                    val previewRestored = if (selectedPhysicalCameraId != null) true else runCatching {
                                        cameraController.bindToLifecycle(lifecycleOwner)
                                    }.isSuccess || runCatching {
                                        cameraController.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                                        cameraController.bindToLifecycle(lifecycleOwner)
                                    }.isSuccess
                                    hdrCaptureInProgress = false
                                    physicalPreviewPaused = false
                                    result.onSuccess { uri ->
                                        viewModel.setControlStatus(
                                            if (previewRestored) "HDR exposure-fused JPEG saved to Pictures/AURAVEX"
                                            else "HDR saved, but live preview could not restart"
                                        )
                                        lastPhotoUri = uri
                                        lastPhotoIsRaw = false
                                        photoMimeType = "image/jpeg"
                                        showPhotoReview = true
                                        Toast.makeText(context, "HDR photo saved", Toast.LENGTH_LONG).show()
                                    }.onFailure { error ->
                                        viewModel.setControlStatus("HDR capture failed: ${error.message ?: "camera error"}")
                                        Toast.makeText(context, "HDR capture failed", Toast.LENGTH_LONG).show()
                                    }
                                }, physicalCameraId = selectedPhysicalCameraId)
                            }
                        ) {
                            Text(if (hdrCaptureInProgress) "CAPTURING HDR…" else "HDR 3-FRAME", color = Gold)
                        }
                    }
                    if (mode == "PHOTO" && selectedStillRawSupported) {
                        TextButton(
                            enabled = hasCameraPermission && !rawCaptureInProgress && !hdrCaptureInProgress && !nightCaptureInProgress && videoRecording == null,
                            onClick = {
                                rawCaptureInProgress = true
                                viewModel.setControlStatus("Preparing RAW capture…")
                                physicalPreviewPaused = selectedPhysicalCameraId != null
                                cameraController.unbind()
                                RawDngCapture.capture(context, selectedCameraId, onComplete = { result ->
                                    val previewRestored = if (selectedPhysicalCameraId != null) true else runCatching {
                                        cameraController.bindToLifecycle(lifecycleOwner)
                                    }.isSuccess || runCatching {
                                        cameraController.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                                        cameraController.bindToLifecycle(lifecycleOwner)
                                    }.isSuccess
                                    rawCaptureInProgress = false
                                    physicalPreviewPaused = false
                                    result.onSuccess { uri ->
                                        viewModel.setControlStatus(
                                            if (previewRestored) "RAW/DNG saved to Pictures/AURAVEX"
                                            else "RAW/DNG saved, but live preview could not restart"
                                        )
                                        Toast.makeText(
                                            context,
                                            if (previewRestored) "RAW/DNG saved" else "RAW saved; reopen camera to restore preview",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        lastPhotoUri = uri
                                        lastPhotoIsRaw = true
                                        photoMimeType = "image/x-adobe-dng"
                                        showPhotoReview = true
                                    }.onFailure { error ->
                                        viewModel.setControlStatus(
                                            if (previewRestored) "RAW capture failed: ${error.message ?: "camera error"}"
                                            else "RAW capture failed and live preview could not restart"
                                        )
                                        Toast.makeText(context, "RAW capture failed", Toast.LENGTH_LONG).show()
                                    }
                                }, physicalCameraId = selectedPhysicalCameraId)
                            }
                        ) { Text(if (rawCaptureInProgress) "CAPTURING RAW…" else "RAW / DNG", color = Gold) }
                    }
                }

                if (mode == "PHOTO" || mode == "PORTRAIT") {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("LOOK PRESETS", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Natural", "Cinematic", "Portrait", "Vivid", "Mono").forEach { preset -> FilterChip(selected = capturePreset == preset, onClick = { capturePreset = preset }, label = { Text(preset) }) }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    TextButton(onClick = { showGallery = true }) { Text("GALLERY", color = Gold) }
                    FilledIconButton(
                        enabled = hasCameraPermission && !videoFinalizing && !rawCaptureInProgress && !hdrCaptureInProgress && !nightCaptureInProgress && !portraitCaptureInProgress,
                        onClick = {
                            if (!hasCameraPermission) {
                                onRequestCameraPermission()
                            } else if (mode == "VIDEO") {
                                val activeRecording = videoRecording
                                if (activeRecording != null) {
                                    videoFinalizing = true
                                    viewModel.setControlStatus("Finalizing video…")
                                    activeRecording.stop()
                                } else {
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                    val values = ContentValues().apply {
                                        put(MediaStore.MediaColumns.DISPLAY_NAME, "AURAVEX_$stamp.mp4")
                                        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AURAVEX")
                                    }
                                    val output = MediaStoreOutputOptions.Builder(
                                        context.contentResolver,
                                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                    ).setContentValues(values).build()
                                    runCatching {
                                        cameraController.setEnabledUseCases(CameraController.VIDEO_CAPTURE)
                                        cameraController.startRecording(
                                            output,
                                            if (VideoCapturePolicy.audioEnabled(audioEnabled, audioPermissionGranted)) AudioConfig.create(true) else AudioConfig.AUDIO_DISABLED,
                                            context.mainExecutor,
                                            androidx.core.util.Consumer { event ->
                                                when (event) {
                                                    is VideoRecordEvent.Start -> {
                                                        videoRecordingStarted = true
                                                        viewModel.setControlStatus(if (audioEnabled) "Recording video with microphone" else "Recording video (silent)")
                                                    }
                                                    is VideoRecordEvent.Finalize -> {
                                                        videoRecording = null
                                                        videoRecordingStarted = false
                                                        videoFinalizing = false
                                                        if (event.hasError()) {
                                                            viewModel.setControlStatus("Video recording failed: ${event.error}")
                                                        } else {
                                                            viewModel.setControlStatus("Video saved to Movies/AURAVEX")
                                                            Toast.makeText(context, "Video saved", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            }
                                        ).also { videoRecording = it }
                                        viewModel.setControlStatus("Starting video…")
                                    }.onFailure {
                                        videoRecording = null
                                        videoRecordingStarted = false
                                        videoFinalizing = false
                                        viewModel.setControlStatus("Could not start video: ${it.message ?: "camera error"}")
                                    }
                                }
                            } else if (mode == "PORTRAIT") {
                                portraitCaptureInProgress = true
                                viewModel.setControlStatus("Capturing portrait source…")
                                capturePhoto(context, cameraController) { sourceUri ->
                                    viewModel.setControlStatus("Segmenting subject and rendering background blur…")
                                    PortraitPhotoProcessor.process(context, sourceUri) { result ->
                                        portraitCaptureInProgress = false
                                        result.onSuccess { portraitUri ->
                                            lastPhotoUri = portraitUri
                                            lastPhotoIsRaw = false
                                            photoMimeType = "image/jpeg"
                                            showPhotoReview = true
                                            viewModel.setControlStatus("Portrait JPEG saved separately; original photo preserved")
                                            Toast.makeText(context, "Portrait photo saved", Toast.LENGTH_SHORT).show()
                                        }.onFailure { error ->
                                            lastPhotoUri = sourceUri
                                            lastPhotoIsRaw = false
                                            photoMimeType = "image/jpeg"
                                            showPhotoReview = true
                                            viewModel.setControlStatus("Portrait processing unavailable; original preserved: ${error.message ?: "segmentation failed"}")
                                            Toast.makeText(context, "Portrait effect unavailable; original photo kept", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            } else if (selectedPhysicalCameraId != null && mode == "PHOTO") {
                                val physicalId = selectedPhysicalCameraId!!
                                coroutineScope.launch {
                                    viewModel.setControlStatus("Opening Camera2 for direct physical sensor capture…")
                                    physicalPreviewPaused = true
                                    cameraController.unbind()
                                    delay(200L)
                                    val captureResult = runCatching {
                                        PhysicalCameraCapture.capture(context, selectedCameraId, physicalId)
                                    }
                                    physicalPreviewPaused = false
                                    captureResult.onSuccess { uri ->
                                        lastPhotoUri = uri
                                        lastPhotoIsRaw = false
                                        photoMimeType = "image/jpeg"
                                        showPhotoReview = true
                                        viewModel.setControlStatus("Physical sensor JPEG saved; selected-sensor preview restarting")
                                    }.onFailure { error ->
                                        viewModel.setControlStatus("Physical sensor capture unavailable: " + (error.message ?: "camera configuration rejected"))
                                        Toast.makeText(context, "Physical sensor capture failed", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                capturePhoto(context, cameraController) { uri ->
                                    lastPhotoUri = uri
                                    lastPhotoIsRaw = false
                                    photoMimeType = "image/jpeg"
                                    selectedFilter = when (capturePreset) { "Cinematic" -> "Film"; "Portrait" -> "Warm"; "Vivid" -> "Vivid"; "Mono" -> "Mono"; else -> "Original" }
                                    showPhotoReview = true
                                    if (autoEnhanceAfterCapture) coroutineScope.launch {
                                        viewModel.setControlStatus("AI scene enhancement started…")
                                        val analysis = withContext(Dispatchers.IO) { runCatching { AiPhotoAnalyzer.analyze(context, uri) } }
                                        analysis.onSuccess { result ->
                                            val enhanced = withContext(Dispatchers.IO) { runCatching { GpuImageProcessor.processAndSave(context, uri, settings = SceneEnhancementPolicy.settings(result.scene), lut = null) } }
                                            enhanced.onSuccess { enhancedUri -> lastPhotoUri = enhancedUri; viewModel.setControlStatus("AI-enhanced copy saved; original capture preserved") }
                                                .onFailure { viewModel.setControlStatus("AI enhancement unavailable; original photo preserved") }
                                        }.onFailure { viewModel.setControlStatus("AI analysis unavailable; original photo preserved") }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.size(66.dp),
                        shape = CircleShape
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (mode == "VIDEO" && videoRecording != null) {
                                Box(Modifier.size(18.dp).background(Color.Red, CircleShape))
                            } else {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(30.dp))
                            }
                            Text(if (mode == "VIDEO") if (videoRecording != null) "STOP" else "REC" else "CAPTURE", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    TextButton(enabled = videoRecording == null, onClick = resetCameraControls) { Text("RESET ALL", color = Gold) }
                }
            }
        }
    }

    if (showSettings) {
        Dialog(onDismissRequest = { showSettings = false }) {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("SETTINGS", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showSettings = false }) { Text("DONE", color = Gold) }
                    }
                    Text("CAPTURE", color = Gold, style = MaterialTheme.typography.labelLarge)
                    Text("PHOTO RESOLUTION", color = Gold, style = MaterialTheme.typography.labelLarge)
                    Text("Choose a target size. CameraX may use the closest supported output on this device.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MAX", "12MP", "8MP", "4MP").forEach { resolution ->
                            FilterChip(selected = selectedPhotoResolution == resolution, onClick = { selectedPhotoResolution = resolution }, label = { Text(if (resolution == "MAX") "MAXIMUM" else resolution) })
                        }
                    }
                    Text("STILL PHOTO PRIORITY", color = Gold, style = MaterialTheme.typography.labelLarge)
                    Text("Choose whether the camera favours image processing quality or a faster shutter response.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = stillCapturePriority == "QUALITY",
                            onClick = { stillCapturePriority = "QUALITY" },
                            label = { Text("MAXIMUM QUALITY") }
                        )
                        FilterChip(
                            selected = stillCapturePriority == "SPEED",
                            onClick = { stillCapturePriority = "SPEED" },
                            label = { Text("FASTER CAPTURE") }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("AI enhance after capture", color = Color.White); Text("Saves an enhanced copy and retains the original", color = Color.LightGray, style = MaterialTheme.typography.bodySmall) }
                        Switch(checked = autoEnhanceAfterCapture, onCheckedChange = { autoEnhanceAfterCapture = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Viewfinder grid", color = Color.White)
                        Switch(checked = showGrid, onCheckedChange = { showGrid = it })
                    }
                    Text("VIDEO DEFAULTS", color = Gold, style = MaterialTheme.typography.labelLarge)
                    Text("Quality: $selectedVideoQuality", color = Color.White)
                    Text("Target frame rate: ${selectedVideoFps} fps (device support dependent)", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Text("CAMERA CAPABILITIES", color = Gold, style = MaterialTheme.typography.labelLarge)
                    cameras.forEach { CameraSummary(it) }
                    Text("Unsupported features are reported rather than simulated. Actual sensor output must be verified on this phone.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showGallery) {
        Dialog(onDismissRequest = { showGallery = false }) {
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("AURAVEX LIBRARY", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showGallery = false }) { Text("CLOSE", color = Gold) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = galleryTab == "PHOTOS",
                            onClick = { galleryTab = "PHOTOS" },
                            label = { Text("PHOTOS") }
                        )
                        FilterChip(
                            selected = galleryTab == "VIDEOS",
                            onClick = { galleryTab = "VIDEOS" },
                            label = { Text("VIDEOS") }
                        )
                    }
                    val displayedMedia = if (galleryTab == "PHOTOS") galleryUris else galleryVideoUris
                    when {
                        galleryLoading -> Text("Loading saved media…", color = Color.LightGray)
                        displayedMedia.isEmpty() -> Text(
                            if (galleryTab == "PHOTOS") "No photos found in Pictures/AURAVEX yet."
                            else "No videos found in Movies/AURAVEX yet.",
                            color = Color.LightGray
                        )
                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(displayedMedia) { mediaUri ->
                                GalleryThumbnail(mediaUri) {
                                    if (galleryTab == "PHOTOS") {
                                        lastPhotoUri = mediaUri
                                        photoMimeType = context.contentResolver.getType(mediaUri) ?: "image/jpeg"
                                        lastPhotoIsRaw = photoMimeType.contains("dng", ignoreCase = true)
                                        showGallery = false
                                        showPhotoReview = true
                                    } else {
                                        val playIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(mediaUri, "video/*")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(playIntent, "Play AURAVEX video"))
                                        }.onFailure {
                                            Toast.makeText(context, "No compatible video player is installed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPhotoReview && lastPhotoUri != null) {
        Dialog(onDismissRequest = { showPhotoReview = false }) {
            Surface(
                color = Panel,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(if (lastPhotoIsRaw) "RAW / DNG REVIEW" else "PHOTO REVIEW", color = Gold, fontWeight = FontWeight.Bold)
                    lastPhotoUri?.let { uri -> PhotoReviewImage(uri, lastPhotoIsRaw, aiPreviewBitmap ?: gradedPreview) }
                    Text(
                        if (lastPhotoIsRaw) "Original RAW sensor data saved as DNG in Pictures/AURAVEX"
                        else "Original JPEG saved in Pictures/AURAVEX",
                        color = Color.LightGray,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        photoMetadata,
                        color = Color.LightGray,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!lastPhotoIsRaw) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                enabled = !aiAnalyzing && aiProcessingUri == null,
                                onClick = {
                                    val source = lastPhotoUri
                                    if (source != null) {
                                        aiAnalyzing = true
                                        coroutineScope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                runCatching { AiPhotoAnalyzer.analyze(context, source) }
                                            }
                                            aiAnalyzing = false
                                            result.onSuccess { analysis ->
                                                aiAnalysis = analysis
                                                aiAnalysisForUri = source
                                                selectedFilter = "Original"
                                                viewModel.setControlStatus("AI scene analysis complete: ${analysis.scene}")
                                            }.onFailure { error ->
                                                Toast.makeText(context, "AI analysis failed: ${error.message ?: "model unavailable"}", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                }
                            ) { Text(if (aiAnalyzing) "ANALYSING…" else "AI ANALYZE", color = Gold) }
                            TextButton(
                                enabled = aiAnalysis != null && aiAnalysisForUri == lastPhotoUri && aiProcessingUri == null,
                                onClick = { aiProcessingUri = lastPhotoUri }
                            ) { Text(if (aiProcessingUri != null) "AI PROCESSING…" else "AI ENHANCE", color = Gold) }
                        }
                        if (aiAnalysis != null && aiAnalysisForUri == lastPhotoUri) {
                            Text(aiAnalysis!!.summary(), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            Text("AI PREVIEW • SCENE-ADAPTIVE DENOISE / DETAIL", color = Gold, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text("NON-DESTRUCTIVE EDITOR", color = Gold, style = MaterialTheme.typography.labelSmall)
                    Text("CROP", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Original", "1:1", "4:5", "16:9").forEach { ratio ->
                            FilterChip(selected = cropSelection == ratio, onClick = { cropSelection = ratio }, label = { Text(ratio) })
                        }
                    }
                    SliderRow("Exposure", editSettings.exposure, -1f, 1f, valueLabel = { String.format(Locale.US, "%.2f EV", it) }) {
                        editSettings = editSettings.copy(exposure = it)
                    }
                    SliderRow("Contrast", editSettings.contrast, 0.5f, 1.5f, valueLabel = { String.format(Locale.US, "%.2f", it) }) {
                        editSettings = editSettings.copy(contrast = it)
                    }
                    SliderRow("Saturation", editSettings.saturation, 0f, 1.8f, valueLabel = { String.format(Locale.US, "%.2f", it) }) {
                        editSettings = editSettings.copy(saturation = it)
                    }
                    SliderRow("Sharpening", editSettings.sharpening, 0f, 0.8f, valueLabel = { String.format(Locale.US, "%.2f", it) }) {
                        editSettings = editSettings.copy(sharpening = it)
                    }
                    SliderRow("Denoise", editSettings.denoise, 0f, 1f, valueLabel = { String.format(Locale.US, "%.2f", it) }) {
                        editSettings = editSettings.copy(denoise = it)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            editSettings = GpuImageSettings(0f, 1f, 1f, 0f, 0f)
                            cropSelection = "Original"
                            selectedFilter = "Original"
                            aiAnalysis = null
                            aiAnalysisForUri = null
                        }) { Text("RESET EDITS", color = Gold) }
                    }
                    Text("FILTER PRESETS", color = Gold, style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Original", "Warm", "Cool", "Film", "Mono", "Vivid").forEach { preset ->
                            FilterChip(selected = selectedFilter == preset, onClick = { aiAnalysisForUri = null; selectedFilter = preset }, label = { Text(preset) })
                        }
                        FilterChip(selected = selectedFilter == "Custom", onClick = { if (customLut != null) { aiAnalysisForUri = null; selectedFilter = "Custom" } }, enabled = customLut != null, label = { Text("Custom") })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { lutPicker.launch(arrayOf("application/octet-stream", "text/plain", "application/x-cube", "*/*")) }) {
                            Text("IMPORT .CUBE LUT", color = Gold)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(
                            onClick = {
                                val photoUri = lastPhotoUri
                                if (photoUri != null) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = photoMimeType
                                        putExtra(Intent.EXTRA_STREAM, photoUri)
                                        clipData = android.content.ClipData.newUri(
                                            context.contentResolver, "AURAVEX photo", photoUri
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Share AURAVEX photo"))
                                    }.onFailure {
                                        Toast.makeText(context, "Unable to open sharing apps", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = lastPhotoUri != null
                        ) {
                            Text("SHARE", color = Gold)
                        }
                        TextButton(
                            enabled = !lastPhotoIsRaw && gpuProcessingUri == null,
                            onClick = { gpuProcessingUri = lastPhotoUri }
                        ) { Text(if (gpuProcessingUri != null) "SAVING…" else "SAVE EDIT", color = Gold) }
                        TextButton(onClick = {
                            val uri = lastPhotoUri
                            if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) }
                            showPhotoReview = false
                            lastPhotoUri = null
                            aiAnalysis = null
                            aiAnalysisForUri = null
                            viewModel.setControlStatus("Photo discarded")
                        }) { Text("DISCARD", color = Color(0xFFFF7777)) }
                        TextButton(onClick = {
                            showPhotoReview = false
                            aiAnalysis = null
                            aiAnalysisForUri = null
                            viewModel.setControlStatus("Photo kept in Pictures/AURAVEX")
                        }) { Text("SAVE", color = Gold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoReviewImage(uri: Uri, isRaw: Boolean, gradedPreview: Bitmap? = null) {
    val context = LocalContext.current
    var rawThumbnail by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var thumbnailAttempted by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri, isRaw) {
        if (isRaw) {
            rawThumbnail = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(uri, Size(1200, 1200), null) }.getOrNull()
            }
            thumbnailAttempted = true
        }
    }
    if (!isRaw) {
        AndroidView(
            factory = { viewContext -> ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                contentDescription = "AURAVEX JPEG photo with LUT preview"
            } },
            update = { view -> if (gradedPreview != null) view.setImageBitmap(gradedPreview) else view.setImageURI(uri) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 520.dp)
        )
    } else if (rawThumbnail != null) {
        AndroidView(
            factory = { viewContext -> ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                contentDescription = "AURAVEX RAW preview thumbnail"
            } },
            update = { it.setImageBitmap(rawThumbnail) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 520.dp)
        )
    } else {
        Text(
            if (thumbnailAttempted) "RAW/DNG saved. This Android device does not provide an embedded preview thumbnail."
            else "Preparing RAW preview…",
            color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun GalleryThumbnail(uri: Uri, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumbnail by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        thumbnail = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(360, 360), null) }.getOrNull()
        }
    }
    AndroidView(
        factory = { viewContext -> ImageView(viewContext).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Saved AURAVEX media"
            setOnClickListener { onClick() }
        } },
        update = { imageView -> imageView.setImageBitmap(thumbnail); imageView.setOnClickListener { onClick() } },
        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
    )
}
@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.Gray, style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    enabled: Boolean = true,
    valueLabel: (Float) -> String = { it.toLong().toString() },
    onValue: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = if (enabled) Color.White else Color.Gray, style = MaterialTheme.typography.labelSmall)
            Text(valueLabel(value), color = if (enabled) Gold else Color.Gray, style = MaterialTheme.typography.labelSmall)
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValue,
            valueRange = min..max,
            enabled = enabled && max > min
        )
    }
}

@Composable
private fun CameraSummary(camera: CameraDeviceSummary) {
    val details = camera.facing + " • ID " + camera.id + " • " +
        String.format("%.1f", camera.megapixels) + " MP • RAW " + camera.rawSupported +
        " • Manual sensor " + camera.manualSensor + " • Manual WB " + camera.manualPostProcessing +
        " • OIS " + camera.opticalStabilization + " • Min focus " +
        String.format("%.1f D", camera.minimumFocusDistanceDiopters) +
        " • Focal length " + (camera.focalLengthsMm.joinToString("/") { String.format("%.1f", it) } + " mm") +
        " • Physical IDs " + camera.physicalCameraIds.size + " • " + camera.hardwareLevel
    Text(details, color = Color.White, style = MaterialTheme.typography.bodySmall)
    Text(
        "RAW sizes: " + camera.rawOutputSizes.ifEmpty { listOf("not exposed") }.joinToString(", ") +
            " • Video sizes: " + camera.videoOutputSizes.ifEmpty { listOf("not reported") }.joinToString(", ") +
            " • AE FPS: " + camera.targetFpsRanges.ifEmpty { listOf("not reported") }.joinToString(", "),
        color = Color.LightGray,
        style = MaterialTheme.typography.bodySmall
    )
}

private fun shutterLabel(ns: Long): String {
    val seconds = ns.coerceAtLeast(1L) / 1_000_000_000.0
    return if (seconds >= 1.0) String.format("%.1fs", seconds)
    else "1/" + (1.0 / seconds).toInt().coerceAtLeast(1)
}
