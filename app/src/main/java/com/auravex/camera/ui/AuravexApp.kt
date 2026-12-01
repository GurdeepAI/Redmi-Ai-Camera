package com.auravex.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.camera.view.LifecycleCameraController
import androidx.camera.core.CameraSelector
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import com.auravex.camera.camera.capturePhoto
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auravex.camera.camera.CameraDeviceSummary

@Composable
fun AuravexApp(hasCameraPermission: Boolean, onRequestCameraPermission: () -> Unit, viewModel: CameraViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraController = remember { LifecycleCameraController(context).apply { cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA } }
    DisposableEffect(hasCameraPermission, lifecycleOwner) {
        if (hasCameraPermission) cameraController.bindToLifecycle(lifecycleOwner)
        onDispose { cameraController.unbind() }
    }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cameras by viewModel.cameras.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf("PHOTO") }
    var selectedFilter by remember { mutableStateOf("NATURAL") }
    var showDiagnostics by remember { mutableStateOf(false) }

    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission) viewModel.discoverCameras()
    }

    Scaffold(containerColor = Color(0xFF090C10)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AURAVEX", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Color(0xFFD5B77A))
                    Text("COMPUTATIONAL PHOTOGRAPHY", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                }
                IconButton(onClick = { showDiagnostics = !showDiagnostics }) {
                    Icon(Icons.Default.Settings, contentDescription = "Camera diagnostics", tint = Color.White)
                }
                IconButton(onClick = { viewModel.setManual(!settings.manualMode) }) {
                    Icon(Icons.Default.Tune, contentDescription = "Manual controls", tint = Color.White)
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (hasCameraPermission) {
                    CameraPreview(cameraController, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(Color(0xFF151C22), RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.CameraAlt, null, tint = Color(0xFFD5B77A), modifier = Modifier.size(44.dp))
                            Text("CAMERA ACCESS REQUIRED", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Allow camera access to start the live viewfinder.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onRequestCameraPermission) { Text("Grant camera access") }
                        }
                    }
                }
                Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = { }, label = { Text("LIVE PREVIEW") })
                    AssistChip(onClick = { }, label = { Text("PRO CONTROLS") })
                }
                if (showDiagnostics) {
                    Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp),
                        color = Color(0xEE111820), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("DETECTED CAMERAS", color = Color(0xFFD5B77A), fontWeight = FontWeight.Bold)
                            if (cameras.isEmpty()) Text("No camera capability data available.", color = Color.White)
                            cameras.forEach { CameraSummary(it) }
                        }
                    }
                }
            }

            val maxZoom = cameras.filter { it.facing == "Back" }.maxOfOrNull { it.maxDigitalZoom }?.coerceAtLeast(1f) ?: 1f
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("ISO", settings.iso.toString())
                Metric("SHUTTER", "1/" + (1_000_000_000L / settings.exposureTimeNs).coerceAtLeast(1))
                Metric("WB", settings.whiteBalanceKelvin.toString() + "K")
                Metric("ZOOM", String.format("%.1fx", settings.zoom))
            }
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("LENS ZOOM", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Text(String.format("%.1fx  /  %.1fx", settings.zoom, maxZoom), color = Color(0xFFD5B77A), style = MaterialTheme.typography.labelSmall)
                }
                Slider(
                    value = settings.zoom.coerceIn(1f, maxZoom),
                    onValueChange = { ratio ->
                        viewModel.updateZoom(ratio.coerceIn(1f, maxZoom))
                        runCatching { cameraController.cameraControl?.setZoomRatio(ratio.coerceIn(1f, maxZoom)) }
                    },
                    valueRange = 1f..maxZoom,
                    enabled = hasCameraPermission && maxZoom > 1f
                )
            }

            if (settings.manualMode) {
                Text("MANUAL CONTROL STATE", color = Color(0xFFD5B77A), style = MaterialTheme.typography.labelLarge)
                SliderRow("ISO", settings.iso.toFloat(), 50f, 3200f) { viewModel.updateIso(it.toInt()) }
                SliderRow("SHUTTER (ns)", settings.exposureTimeNs.toFloat(), 100_000f, 500_000_000f) { viewModel.updateExposure(it.toLong()) }
                SliderRow("WHITE BALANCE (K)", settings.whiteBalanceKelvin.toFloat(), 2000f, 10000f) { viewModel.updateWhiteBalance(it.toInt()) }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("NATURAL", "CINEMA", "PORTRAIT", "MONO", "VINTAGE", "COOL")) { filter ->
                    FilterChip(selected = selectedFilter == filter, onClick = { selectedFilter = filter }, label = { Text(filter) })
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("PHOTO", "PRO", "NIGHT", "PORTRAIT", "VIDEO").forEach { item ->
                    TextButton(onClick = { mode = item; viewModel.setManual(item == "PRO") }) {
                        Text(item, color = if (mode == item) Color(0xFFD5B77A) else Color.LightGray)
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround) {
                TextButton(onClick = { showDiagnostics = true }) { Text("LENSES") }
                FilledIconButton(onClick = { if (hasCameraPermission) capturePhoto(context, cameraController) else onRequestCameraPermission() }, modifier = Modifier.size(72.dp), shape = CircleShape) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Capture photo", modifier = Modifier.size(32.dp))
                }
                TextButton(onClick = { showDiagnostics = true }) { Text("INFO") }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.Gray, style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SliderRow(label: String, value: Float, min: Float, max: Float, onValue: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
            Text(value.toLong().toString(), color = Color(0xFFD5B77A), style = MaterialTheme.typography.labelSmall)
        }
        Slider(value = value.coerceIn(min, max), onValueChange = onValue, valueRange = min..max)
    }
}

@Composable
private fun CameraSummary(camera: CameraDeviceSummary) {
    val details = camera.facing + " • ID " + camera.id + " • " +
        String.format("%.1f", camera.megapixels) + " MP • RAW " + camera.rawSupported +
        " • Manual " + camera.manualSensor + " • OIS " + camera.opticalStabilization +
        " • " + camera.hardwareLevel
    Text(details, color = Color.White, style = MaterialTheme.typography.bodySmall)
}
