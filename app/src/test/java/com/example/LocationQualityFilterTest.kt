package com.example

import com.example.service.LocationQualityFilter
import com.example.service.LocationSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationQualityFilterTest {

    @Test
    fun `first valid fix is always accepted immediately`() {
        val sample = LocationSample(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 120f,
            timeMillis = 1_000_000L,
            provider = "network",
        )
        assertTrue(LocationQualityFilter.isBetterLocation(sample, current = null))
    }

    @Test
    fun `invalid or null-island coordinates are rejected`() {
        val nullIsland = LocationSample(0.0, 0.0, 5f, 1_000_000L, "gps")
        val nanSample = LocationSample(Double.NaN, 77.5, 5f, 1_000_000L, "gps")
        val outOfRange = LocationSample(95.0, 77.5, 5f, 1_000_000L, "gps")

        assertFalse(LocationQualityFilter.isBetterLocation(nullIsland, null))
        assertFalse(LocationQualityFilter.isBetterLocation(nanSample, null))
        assertFalse(LocationQualityFilter.isBetterLocation(outOfRange, null))
    }

    @Test
    fun `accurate GNSS fix replaces coarse network fix while noisy jump is rejected`() {
        val networkFix = LocationSample(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 65f,
            timeMillis = 1_000_000L,
            provider = "network",
        )
        val gnssFix = LocationSample(
            latitude = 12.9717,
            longitude = 77.5947,
            accuracyMeters = 6f,
            timeMillis = 1_002_000L,
            provider = "gps",
        )
        val noisyJump = LocationSample(
            latitude = 12.9750,
            longitude = 77.5990,
            accuracyMeters = 180f,
            timeMillis = 1_003_000L,
            provider = "network",
        )

        assertTrue(LocationQualityFilter.isBetterLocation(gnssFix, networkFix))
        assertFalse(LocationQualityFilter.isBetterLocation(noisyJump, gnssFix))
    }

    @Test
    fun `significantly older cached fix does not overwrite a fresh live fix`() {
        val liveFix = LocationSample(12.9716, 77.5946, 10f, 1_060_000L, "fused")
        val staleFix = LocationSample(12.9700, 77.5900, 4f, 1_000_000L, "gps")

        assertFalse(LocationQualityFilter.isBetterLocation(staleFix, liveFix))
    }

    @Test
    fun `steady state threshold triggers only on fresh accurate fix`() {
        val now = 2_000_000L
        val freshAccurate = LocationSample(12.9716, 77.5946, 12f, now - 2_000L, "gps")
        val freshCoarse = LocationSample(12.9716, 77.5946, 65f, now - 1_000L, "network")
        val oldAccurate = LocationSample(12.9716, 77.5946, 5f, now - 60_000L, "gps")

        assertTrue(LocationQualityFilter.isAccurateEnoughForSteadyState(freshAccurate, now))
        assertFalse(LocationQualityFilter.isAccurateEnoughForSteadyState(freshCoarse, now))
        assertFalse(LocationQualityFilter.isAccurateEnoughForSteadyState(oldAccurate, now))
    }

    @Test
    fun `usable last known rejects fixes older than 30 minutes`() {
        val now = 5_000_000L
        val recent = LocationSample(12.9716, 77.5946, 20f, now - 5 * 60_000L, "fused")
        val tooOld = LocationSample(12.9716, 77.5946, 5f, now - 45 * 60_000L, "gps")

        assertTrue(LocationQualityFilter.isUsableLastKnown(recent, now))
        assertFalse(LocationQualityFilter.isUsableLastKnown(tooOld, now))
    }
}
