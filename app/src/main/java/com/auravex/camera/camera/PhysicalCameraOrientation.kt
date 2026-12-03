package com.auravex.camera.camera

/** Pure orientation math shared by physical-camera capture and JVM tests. */
internal object PhysicalCameraOrientation {
    fun jpegOrientation(
        sensorOrientationDegrees: Int,
        displayRotationDegrees: Int,
        frontFacing: Boolean
    ): Int {
        val sensor = ((sensorOrientationDegrees % 360) + 360) % 360
        val display = ((displayRotationDegrees % 360) + 360) % 360
        return if (frontFacing) (sensor - display + 360) % 360
        else (sensor + display) % 360
    }
}
