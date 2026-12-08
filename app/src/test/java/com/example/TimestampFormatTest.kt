package com.example

import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampOverlayFormatter
import com.example.data.TimestampFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class TimestampFormatTest {

    private fun fixedUtcEpochMillis(): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(2026, Calendar.NOVEMBER, 27, 14, 35, 8)
        }
        return cal.timeInMillis
    }

    @Test
    fun stampConfigDefaultsEnableProminentDateAndTimeOverlay() {
        val config = StampConfig()
        assertTrue(config.showTimestamp)
        assertEquals(TimestampFormat.FULL_DAY_TZ, config.timestampFormat)
    }

    @Test
    fun formatTimestamp_standard24Hour() {
        val formatted = GeoFormatters.formatTimestamp(
            millis = fixedUtcEpochMillis(),
            format = TimestampFormat.STANDARD_24H,
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("27 Nov 2026 • 14:35:08", formatted)
    }

    @Test
    fun formatTimestamp_standard12Hour() {
        val formatted = GeoFormatters.formatTimestamp(
            millis = fixedUtcEpochMillis(),
            format = TimestampFormat.STANDARD_12H,
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("27 Nov 2026 • 02:35:08 PM", formatted)
    }

    @Test
    fun formatTimestamp_fullDayAndTimezone() {
        val formatted = GeoFormatters.formatTimestamp(
            millis = fixedUtcEpochMillis(),
            format = TimestampFormat.FULL_DAY_TZ,
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("Fri, 27 Nov 2026 • 02:35:08 PM UTC", formatted)
    }

    @Test
    fun formatTimestamp_iso8601WithTimezone() {
        val formatted = GeoFormatters.formatTimestamp(
            millis = fixedUtcEpochMillis(),
            format = TimestampFormat.ISO_UTC,
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("2026-11-27 14:35:08 UTC", formatted)
    }

    @Test
    fun formatTimestamp_respectsTargetTimezoneOffset() {
        val formatted = GeoFormatters.formatTimestamp(
            millis = fixedUtcEpochMillis(),
            format = TimestampFormat.STANDARD_24H,
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("Asia/Kolkata"),
        )
        // 14:35:08 UTC + 05:30 = 20:05:08 IST
        assertEquals("27 Nov 2026 • 20:05:08", formatted)
    }

    @Test
    fun stampOverlayFormatter_includesDateTimeAlongsideCoordinatesAltitudeAndBearing() {
        val telemetry = GpsTelemetry(
            latitude = 37.7749,
            longitude = -122.4194,
            altitudeMeters = 52.4,
            accuracyMeters = 4.5f,
            headingDegrees = 135f,
            timestampMillis = fixedUtcEpochMillis(),
        )
        val formatted = StampOverlayFormatter.format(
            telemetry = telemetry,
            config = StampConfig(
                showCoordinates = true,
                showAltitude = true,
                showCompass = true,
                showTimestamp = true,
                timestampFormat = TimestampFormat.STANDARD_24H,
            ),
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertTrue(formatted.coordsText.contains("37.774900° N"))
        assertTrue(formatted.coordsText.contains("122.419400° W"))
        assertTrue(formatted.metricsLine.contains("ALT 52.4 m"))
        assertTrue(formatted.metricsLine.contains("HDG 135° SE"))
        assertEquals("27 Nov 2026 • 14:35:08", formatted.timestampText)
    }

    @Test
    fun stampOverlayFormatter_hidesDateTimeWhenDisabled() {
        val telemetry = GpsTelemetry(
            latitude = 37.7749,
            longitude = -122.4194,
            altitudeMeters = 52.4,
            headingDegrees = 90f,
            timestampMillis = fixedUtcEpochMillis(),
        )
        val formatted = StampOverlayFormatter.format(
            telemetry = telemetry,
            config = StampConfig(showTimestamp = false),
            locale = Locale.US,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("", formatted.timestampText)
        assertFalse(formatted.coordsText.isBlank())
    }

    @Test
    fun exifGpsDateAndTimeAndBearing_formatToStandardExifStrings() {
        assertEquals("2026:11:27", GeoFormatters.formatExifGpsDate(fixedUtcEpochMillis()))
        assertEquals("14/1,35/1,8/1", GeoFormatters.formatExifGpsTime(fixedUtcEpochMillis()))
        assertEquals("2455/10", GeoFormatters.formatExifCompassBearing(245.5f))
        assertEquals("0/10", GeoFormatters.formatExifCompassBearing(360f))
    }
}
