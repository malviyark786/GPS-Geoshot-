package com.example

import androidx.camera.core.ImageCapture
import com.example.data.CameraFlashMode
import com.example.viewmodel.toCameraFlashMode
import com.example.viewmodel.toImageCaptureFlashMode
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraFlashModeTest {

    @Test
    fun nextCyclesAutoToOnToOffToAuto() {
        assertEquals(CameraFlashMode.ON, CameraFlashMode.AUTO.next())
        assertEquals(CameraFlashMode.OFF, CameraFlashMode.ON.next())
        assertEquals(CameraFlashMode.AUTO, CameraFlashMode.OFF.next())
    }

    @Test
    fun mapsBidirectionallyWithCameraXImageCaptureFlashModes() {
        assertEquals(ImageCapture.FLASH_MODE_AUTO, CameraFlashMode.AUTO.toImageCaptureFlashMode())
        assertEquals(ImageCapture.FLASH_MODE_ON, CameraFlashMode.ON.toImageCaptureFlashMode())
        assertEquals(ImageCapture.FLASH_MODE_OFF, CameraFlashMode.OFF.toImageCaptureFlashMode())

        assertEquals(CameraFlashMode.AUTO, ImageCapture.FLASH_MODE_AUTO.toCameraFlashMode())
        assertEquals(CameraFlashMode.ON, ImageCapture.FLASH_MODE_ON.toCameraFlashMode())
        assertEquals(CameraFlashMode.OFF, ImageCapture.FLASH_MODE_OFF.toCameraFlashMode())
    }
}
