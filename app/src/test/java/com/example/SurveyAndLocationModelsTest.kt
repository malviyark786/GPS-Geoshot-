package com.example

import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampOverlayFormatter
import com.example.data.buildOverlappedLocationLines
import com.example.data.buildRevenueSummaryLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveyAndLocationModelsTest {

    @Test
    fun encodePlusCode_bengaluruCoordinates_matchesOpenLocationCode() {
        val code = GeoFormatters.encodePlusCode(12.971599, 77.594563)
        // Standard 10-character OLC format: 8 chars + '+' + 2 chars
        assertEquals(11, code.length)
        assertEquals('+', code[8])
        assertTrue(code.startsWith("7J4VXH"))
    }

    @Test
    fun buildOverlappedLocationLines_populatesFullHierarchyWhenGeocoderBlank() {
        val telemetry = GpsTelemetry(
            latitude = 13.2473,
            longitude = 77.7126,
            addressLine = "NH 44",
            villageOrWard = "Devanahalli",
            talukOrSubDistrict = "Devanahalli",
            district = "Bengaluru Rural",
            state = "Karnataka",
            postalCode = "562110",
            countryName = "India",
            plusCode = "7J5V6P82+7R",
        )
        val config = StampConfig(showAddress = true, showRevenueDetails = true)
        val (line1, line2) = buildOverlappedLocationLines(telemetry, config)
        assertEquals("NH 44, Devanahalli", line1)
        assertTrue(line2.contains("Bengaluru Rural"))
        assertTrue(line2.contains("Karnataka"))
        assertTrue(line2.contains("PIN 562110"))
        assertTrue(line2.contains("India"))

        val areaLine = buildRevenueSummaryLine(telemetry, config)
        assertTrue(areaLine.contains("AREA: Devanahalli, Bengaluru Rural"))
        assertTrue(areaLine.contains("7J5V6P82+7R"))

        val formatted = StampOverlayFormatter.format(telemetry, config)
        assertEquals(areaLine, formatted.revenueText)
        assertEquals("NH 44, Devanahalli", formatted.addressLine1)
    }
}
