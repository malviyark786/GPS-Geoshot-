package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CoordinateFormat
import com.example.data.GeoFormatters
import com.example.data.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("GPS Geoshot", appName)
    }

    @Test
    fun `format coordinates and telemetry accurately`() {
        val decimal = GeoFormatters.formatCoordinates(37.774929, -122.419416, CoordinateFormat.DECIMAL)
        assertEquals("37.774929° N, 122.419416° W", decimal)

        val dms = GeoFormatters.formatCoordinates(37.774929, -122.419416, CoordinateFormat.DMS)
        assertTrue(dms.contains("37°46'"))
        assertTrue(dms.contains("122°25'"))

        assertEquals("000° N", GeoFormatters.formatCompass(0f))
        assertEquals("090° E", GeoFormatters.formatCompass(90f))
        assertEquals("225° SW", GeoFormatters.formatCompass(225f))
        assertEquals("100.0 m", GeoFormatters.formatAltitude(100.0, UnitSystem.METRIC))
        assertEquals("328 ft", GeoFormatters.formatAltitude(100.0, UnitSystem.IMPERIAL))
    }
}
