package com.example

import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.buildOverlappedLocationLines
import com.example.data.buildRevenueSummaryLine
import com.example.data.resolveEffectiveSurveyNumber
import com.example.data.resolveSurveyLabelPrefix
import com.example.service.StateLandRecordPortalHelper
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
    fun resolveEffectiveSurveyNumber_combinesManualOrAutoWithSubDivision() {
        val telemetry = GpsTelemetry(autoSurveyNumber = "142", autoSurveyKind = "SURVEY NO")
        val autoConfig = StampConfig(
            showSurveyNumber = true,
            autoFetchSurveyNumber = true,
            surveySubDivision = "2B",
        )
        assertEquals("142/2B", resolveEffectiveSurveyNumber(telemetry, autoConfig))

        val manualConfig = autoConfig.copy(surveyNumber = "88", surveySubDivision = "1A")
        assertEquals("88/1A", resolveEffectiveSurveyNumber(telemetry, manualConfig))

        // Should not double-append if already contains '/'
        val alreadySubdivided = autoConfig.copy(surveyNumber = "88/3", surveySubDivision = "1A")
        assertEquals("88/3", resolveEffectiveSurveyNumber(telemetry, alreadySubdivided))
    }

    @Test
    fun resolveSurveyLabelPrefix_distinguishesOfficialSurveyVsPlotRef() {
        val plotTelemetry = GpsTelemetry(autoSurveyNumber = "P-14", autoSurveyKind = "PLOT / REF")
        val autoCfg = StampConfig(showSurveyNumber = true, autoFetchSurveyNumber = true)
        assertEquals("PLOT / REF", resolveSurveyLabelPrefix(plotTelemetry, autoCfg))

        val manualCfg = autoCfg.copy(surveyNumber = "142")
        assertEquals("SURVEY NO", resolveSurveyLabelPrefix(plotTelemetry, manualCfg))
    }

    @Test
    fun buildOverlappedLocationLines_populatesFullHierarchyWhenGeocoderBlank() {
        val telemetry = GpsTelemetry(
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

        val revLine = buildRevenueSummaryLine(telemetry, config)
        assertTrue(revLine.contains("REV: Devanahalli, Bengaluru Rural"))
        assertTrue(revLine.contains("7J5V6P82+7R"))
    }

    @Test
    fun stateLandRecordPortalHelper_resolvesStateAndFallbackPortals() {
        val ka = StateLandRecordPortalHelper.resolvePortal("Karnataka", 12.97, 77.59)
        assertTrue(ka.portalName.contains("Karnataka"))
        assertTrue(ka.url.contains("karnataka.gov.in"))

        val mh = StateLandRecordPortalHelper.resolvePortal("Maharashtra", 18.52, 73.85)
        assertTrue(mh.portalName.contains("Maharashtra"))

        val fallback = StateLandRecordPortalHelper.resolvePortal("", 12.9716, 77.5946)
        assertTrue(fallback.portalName.contains("Bhuvan"))
        assertTrue(fallback.url.contains("12.971600"))
    }
}
