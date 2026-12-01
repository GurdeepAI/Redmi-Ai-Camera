package com.auravex.camera.ui
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.auravex.camera.camera.CameraCapabilityRepository
import com.auravex.camera.camera.CameraDeviceSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ManualSettings(
    val iso: Int = 100,
    val exposureTimeNs: Long = 8_000_000L,
    val whiteBalanceKelvin: Int = 5500,
    val zoom: Float = 1f,
    val exposureCompensationIndex: Int = 0,
    val focusDistanceDiopters: Float = 0f,
    val manualFocusEnabled: Boolean = false,
    val manualMode: Boolean = false
)
class CameraViewModel(application: Application) : AndroidViewModel(application) {
    private val _settings = MutableStateFlow(ManualSettings())
    val settings: StateFlow<ManualSettings> = _settings.asStateFlow()
    private val _cameras = MutableStateFlow<List<CameraDeviceSummary>>(emptyList())
    val cameras: StateFlow<List<CameraDeviceSummary>> = _cameras.asStateFlow()
    private val _controlStatus = MutableStateFlow("Camera controls are ready")
    val controlStatus: StateFlow<String> = _controlStatus.asStateFlow()
    fun setControlStatus(value: String) { _controlStatus.value = value }
    fun discoverCameras() { _cameras.value = CameraCapabilityRepository(getApplication()).discover() }
    fun updateIso(value: Int) { _settings.value = _settings.value.copy(iso = value.coerceAtLeast(50)) }
    fun updateExposure(value: Long) { _settings.value = _settings.value.copy(exposureTimeNs = value.coerceAtLeast(100_000L)) }
    fun updateWhiteBalance(value: Int) { _settings.value = _settings.value.copy(whiteBalanceKelvin = value.coerceIn(2000, 10000)) }
    fun updateZoom(value: Float) { _settings.value = _settings.value.copy(zoom = value.coerceIn(1f, 10f)) }
    fun updateExposureCompensation(value: Int) { _settings.value = _settings.value.copy(exposureCompensationIndex = value) }
    fun updateFocusDistance(value: Float) { _settings.value = _settings.value.copy(focusDistanceDiopters = value.coerceAtLeast(0f)) }
    fun setManualFocus(enabled: Boolean) { _settings.value = _settings.value.copy(manualFocusEnabled = enabled) }
    fun setManual(enabled: Boolean) { _settings.value = _settings.value.copy(manualMode = enabled, manualFocusEnabled = if (enabled) _settings.value.manualFocusEnabled else false) }
    fun resetCameraSettings() { _settings.value = ManualSettings() }
}
