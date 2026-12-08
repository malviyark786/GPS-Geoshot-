package com.example

import com.example.data.GpsSignalQuality
import com.example.data.classifyGpsSignalQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsSignalQualityTest {

    @Test
    fun noLocationPermissionReturnsNoPermission() {
        val quality = classifyGpsSignalQuality(
            hasLocationPermission = false,
            hasFix = true,
            accuracyMeters = 3.5f,
        )
        assertEquals(GpsSignalQuality.NO_PERMISSION, quality)
        assertEquals(0, quality.filledBars)
        assertFalse(quality.isOptimalForGeotagging)
    }

    @Test
    fun gpsDisabledReturnsGpsDisabled() {
        val qualityWithPerm = classifyGpsSignalQuality(
            hasLocationPermission = true,
            hasFix = true,
            accuracyMeters = 4.0f,
            isGpsEnabled = false,
        )
        assertEquals(GpsSignalQuality.GPS_DISABLED, qualityWithPerm)
        assertEquals(0, qualityWithPerm.filledBars)
        assertFalse(qualityWithPerm.isOptimalForGeotagging)

        val qualityWithoutPerm = classifyGpsSignalQuality(
            hasLocationPermission = false,
            hasFix = false,
            accuracyMeters = null,
            isGpsEnabled = false,
        )
        assertEquals(GpsSignalQuality.GPS_DISABLED, qualityWithoutPerm)
    }

    @Test
    fun missingFixReturnsSearching() {
        val quality = classifyGpsSignalQuality(
            hasLocationPermission = true,
            hasFix = false,
            accuracyMeters = null,
            isGpsEnabled = true,
        )
        assertEquals(GpsSignalQuality.SEARCHING, quality)
        assertEquals(0, quality.filledBars)
        assertFalse(quality.isOptimalForGeotagging)
    }

    @Test
    fun accuracyThresholdsClassifyIntoExpectedSignalTiers() {
        val excellent = classifyGpsSignalQuality(true, true, 4.2f)
        assertEquals(GpsSignalQuality.EXCELLENT, excellent)
        assertEquals(4, excellent.filledBars)
        assertTrue(excellent.isOptimalForGeotagging)

        val excellentBoundary = classifyGpsSignalQuality(true, true, 8.0f)
        assertEquals(GpsSignalQuality.EXCELLENT, excellentBoundary)

        val good = classifyGpsSignalQuality(true, true, 12.5f)
        assertEquals(GpsSignalQuality.GOOD, good)
        assertEquals(3, good.filledBars)
        assertTrue(good.isOptimalForGeotagging)

        val fair = classifyGpsSignalQuality(true, true, 24.0f)
        assertEquals(GpsSignalQuality.FAIR, fair)
        assertEquals(2, fair.filledBars)
        assertFalse(fair.isOptimalForGeotagging)

        val poor = classifyGpsSignalQuality(true, true, 45.0f)
        assertEquals(GpsSignalQuality.POOR, poor)
        assertEquals(1, poor.filledBars)
        assertFalse(poor.isOptimalForGeotagging)
    }

    @Test
    fun missingOrNonFiniteAccuracyWithFixFallsBackToFair() {
        assertEquals(GpsSignalQuality.FAIR, classifyGpsSignalQuality(true, true, null))
        assertEquals(GpsSignalQuality.FAIR, classifyGpsSignalQuality(true, true, Float.NaN))
        assertEquals(GpsSignalQuality.FAIR, classifyGpsSignalQuality(true, true, -5f))
    }
}
