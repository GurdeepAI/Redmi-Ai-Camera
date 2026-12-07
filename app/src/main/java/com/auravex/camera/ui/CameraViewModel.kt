package com.auravex.camera.ui
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.auravex.camera.camera.CameraCapabilityRepository
import com.auravex.camera.camera.CameraDeviceSummary
import com.auravex.camera.camera.CameraSettingPolicy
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
    fun updateIso(value: Int) { _settings.value = _settings.value.copy(iso = CameraSettingPolicy.iso(value)) }
    fun updateExposure(value: Long) { _settings.value = _settings.value.copy(exposureTimeNs = CameraSettingPolicy.exposureTimeNs(value)) }
    fun updateWhiteBalance(value: Int) { _settings.value = _settings.value.copy(whiteBalanceKelvin = CameraSettingPolicy.whiteBalanceKelvin(value)) }
    fun updateZoom(value: Float, deviceMaximum: Float = 10f) { _settings.value = _settings.value.copy(zoom = CameraSettingPolicy.zoom(value, deviceMaximum)) }
    fun updateExposureCompensation(value: Int, minimum: Int = -12, maximum: Int = 12) {
        _settings.value = _settings.value.copy(exposureCompensationIndex = CameraSettingPolicy.exposureCompensation(value, minimum, maximum))
    }
    fun updateFocusDistance(value: Float, deviceMaximum: Float = 10f) {
        _settings.value = _settings.value.copy(focusDistanceDiopters = CameraSettingPolicy.focusDistanceDiopters(value, deviceMaximum))
    }
    fun setManualFocus(enabled: Boolean) { _settings.value = _settings.value.copy(manualFocusEnabled = enabled) }
    fun setManual(enabled: Boolean) { _settings.value = _settings.value.copy(manualMode = enabled, manualFocusEnabled = if (enabled) _settings.value.manualFocusEnabled else false) }
    fun resetCameraSettings() { _settings.value = ManualSettings() }
}
