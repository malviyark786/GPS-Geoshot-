package com.example

import com.example.ui.components.CameraZoomMath
import com.example.ui.components.PhotoZoomMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoZoomMathTest {

    @Test
    fun clampZoom_respectsMinAndMaxBounds() {
        assertEquals(1f, PhotoZoomMath.clampZoom(0.2f), 0.001f)
        assertEquals(2.5f, PhotoZoomMath.clampZoom(2.5f), 0.001f)
        assertEquals(5f, PhotoZoomMath.clampZoom(12f), 0.001f)
        assertEquals(1f, PhotoZoomMath.clampZoom(Float.NaN), 0.001f)
    }

    @Test
    fun stepZoomInAndOut_incrementAndDecrementWithinLimits() {
        assertEquals(1.5f, PhotoZoomMath.stepZoomIn(1f), 0.001f)
        assertEquals(5f, PhotoZoomMath.stepZoomIn(4.8f), 0.001f)
        assertEquals(2f, PhotoZoomMath.stepZoomOut(2.5f), 0.001f)
        assertEquals(1f, PhotoZoomMath.stepZoomOut(1.2f), 0.001f)
    }

    @Test
    fun toggleDoubleTapZoom_togglesBetween1xAnd2_5x() {
        assertEquals(2.5f, PhotoZoomMath.toggleDoubleTapZoom(1f), 0.001f)
        assertEquals(1f, PhotoZoomMath.toggleDoubleTapZoom(2.5f), 0.001f)
        assertEquals(1f, PhotoZoomMath.toggleDoubleTapZoom(1.5f), 0.001f)
    }

    @Test
    fun clampPanOffset_staysZeroAt1xAndClampsWhenZoomed() {
        val (x1, y1) = PhotoZoomMath.clampPanOffset(150f, -200f, 1f, 1000f, 2000f)
        assertEquals(0f, x1, 0.001f)
        assertEquals(0f, y1, 0.001f)

        // At 2x scale on 1000x2000 container, maxOffsetX = 500, maxOffsetY = 1000
        val (x2, y2) = PhotoZoomMath.clampPanOffset(900f, -1500f, 2f, 1000f, 2000f)
        assertEquals(500f, x2, 0.001f)
        assertEquals(-1000f, y2, 0.001f)
    }

    @Test
    fun cameraZoomMath_stepsSmoothlyAndBuildsPresets() {
        assertEquals(1f, CameraZoomMath.stepCameraZoomIn(0.6f, 0.6f, 8f), 0.001f)
        assertEquals(1.5f, CameraZoomMath.stepCameraZoomIn(1f, 0.6f, 8f), 0.001f)
        assertEquals(3f, CameraZoomMath.stepCameraZoomIn(2f, 0.6f, 8f), 0.001f)

        assertEquals(0.6f, CameraZoomMath.stepCameraZoomOut(1f, 0.6f, 8f), 0.001f)
        assertEquals(1.5f, CameraZoomMath.stepCameraZoomOut(2f, 0.6f, 8f), 0.001f)
        assertEquals(1f, CameraZoomMath.stepCameraZoomOut(1f, 1f, 4f), 0.001f)

        val widePresets = CameraZoomMath.buildZoomPresets(0.6f, 8f)
        assertEquals(listOf(0.6f, 1.0f, 2.0f, 4.0f), widePresets)

        val modestPresets = CameraZoomMath.buildZoomPresets(1.0f, 1.8f)
        assertEquals(listOf(1.0f, 1.8f), modestPresets)
        assertTrue(CameraZoomMath.formatCameraZoom(1.0f) == "1x")
        assertTrue(CameraZoomMath.formatCameraZoom(0.6f) == "0.6x")
    }

    @Test
    fun resolveEffectiveZoomRange_fallsBackToSoftwareZoomWhenHardwareIsFixed() {
        val hwRange = CameraZoomMath.resolveEffectiveZoomRange(0.6f, 8.0f)
        assertEquals(0.6f, hwRange.minZoom, 0.001f)
        assertEquals(8.0f, hwRange.maxZoom, 0.001f)
        assertEquals(false, hwRange.useSoftwareZoom)

        val fixedRange = CameraZoomMath.resolveEffectiveZoomRange(1.0f, 1.0f)
        assertEquals(1.0f, fixedRange.minZoom, 0.001f)
        assertEquals(4.0f, fixedRange.maxZoom, 0.001f)
        assertEquals(true, fixedRange.useSoftwareZoom)

        val invalidRange = CameraZoomMath.resolveEffectiveZoomRange(Float.NaN, Float.NaN)
        assertEquals(1.0f, invalidRange.minZoom, 0.001f)
        assertEquals(4.0f, invalidRange.maxZoom, 0.001f)
        assertEquals(true, invalidRange.useSoftwareZoom)
    }

    @Test
    fun toggleDoubleTapCameraZoom_togglesBetweenBaseAnd2xWithinBounds() {
        assertEquals(2.0f, CameraZoomMath.toggleDoubleTapCameraZoom(1.0f, 1.0f, 4.0f), 0.001f)
        assertEquals(1.0f, CameraZoomMath.toggleDoubleTapCameraZoom(2.0f, 1.0f, 4.0f), 0.001f)
        assertEquals(2.0f, CameraZoomMath.toggleDoubleTapCameraZoom(0.6f, 0.6f, 8.0f), 0.001f)
        assertEquals(1.5f, CameraZoomMath.toggleDoubleTapCameraZoom(1.0f, 1.0f, 1.5f), 0.001f)
    }

    @Test
    fun calculateFocalPinchTransform_zoomsAroundFocalCentroidAndResetsAt1x() {
        // Pinch at (300, 500) on 1000x1000 container (focalX = -200, focalY = 0) from 1x -> 2x
        val (scale, tx, ty) = PhotoZoomMath.calculateFocalPinchTransform(
            currentScale = 1f,
            currentOffsetX = 0f,
            currentOffsetY = 0f,
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 300f,
            centroidY = 500f,
            containerWidth = 1000f,
            containerHeight = 1000f,
        )
        assertEquals(2f, scale, 0.001f)
        assertEquals(200f, tx, 0.001f)
        assertEquals(0f, ty, 0.001f)

        // Zooming back down to 1x resets pan offset cleanly to (0, 0)
        val (resetScale, rx, ry) = PhotoZoomMath.calculateFocalPinchTransform(
            currentScale = 2f,
            currentOffsetX = 200f,
            currentOffsetY = -120f,
            zoomChange = 0.4f,
            panX = 30f,
            panY = -20f,
            centroidX = 500f,
            centroidY = 500f,
            containerWidth = 1000f,
            containerHeight = 1000f,
        )
        assertEquals(1f, resetScale, 0.001f)
        assertEquals(0f, rx, 0.001f)
        assertEquals(0f, ry, 0.001f)
    }
}
