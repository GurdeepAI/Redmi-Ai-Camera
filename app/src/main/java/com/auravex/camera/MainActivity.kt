package com.auravex.camera
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auravex.camera.ui.AuravexApp
import com.auravex.camera.ui.CameraViewModel
import com.auravex.camera.ui.theme.AuravexTheme

class MainActivity : ComponentActivity() {
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showApp(granted)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        showApp(granted)
    }
    private fun showApp(granted: Boolean) {
        setContent {
            AuravexTheme {
                val vm: CameraViewModel = viewModel()
                AuravexApp(granted, { permissionLauncher.launch(Manifest.permission.CAMERA) }, vm)
            }
        }
    }
}
