package com.example.data

import java.util.Locale
import java.util.TimeZone

/**
 * Unified formatted overlay payload shared by both the live Compose viewfinder
 * and the Canvas JPEG stamp renderer to guarantee WYSIWYG parity.
 */
data class FormattedStampOverlay(
    val customTag: String,
    val surveyText: String,
    val revenueText: String,
    val coordsText: String,
    val addressLine1: String,
    val addressLine2: String,
    val addressCombined: String,
    val metricsLine: String,
    val timestampText: String,
)

object StampOverlayFormatter {
    fun format(
        telemetry: GpsTelemetry,
        config: StampConfig,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): FormattedStampOverlay {
        val customTag = if (config.showCustomTag && config.customTag.isNotBlank()) {
            config.customTag.trim()
        } else {
            ""
        }

        val effectiveSurvey = resolveEffectiveSurveyNumber(telemetry, config)
        val surveyText = if (effectiveSurvey.isNotEmpty()) {
            "${resolveSurveyLabelPrefix(telemetry, config)}: $effectiveSurvey"
        } else {
            ""
        }
        val revenueText = buildRevenueSummaryLine(telemetry, config)

        val coordsText = if (config.showCoordinates) {
            GeoFormatters.formatCoordinates(
                telemetry.latitude,
                telemetry.longitude,
                config.coordinateFormat,
            )
        } else {
            ""
        }

        val (addr1, addr2) = buildOverlappedLocationLines(telemetry, config)
        val addrCombined = listOf(addr1, addr2).filter { it.isNotBlank() }.joinToString(", ")

        val metricsLine = buildList {
            if (config.showAltitude && telemetry.altitudeMeters != null) {
                add("ALT ${GeoFormatters.formatAltitude(telemetry.altitudeMeters, config.unitSystem)}")
            }
            if (config.showCompass) {
                add("HDG ${GeoFormatters.formatCompass(telemetry.headingDegrees)}")
            }
            if (config.showAccuracy && telemetry.accuracyMeters != null) {
                add("ACC ${GeoFormatters.formatAccuracy(telemetry.accuracyMeters, config.unitSystem)}")
            }
        }.joinToString("  •  ")

        val timestampText = if (config.showTimestamp) {
            GeoFormatters.formatTimestamp(
                millis = telemetry.timestampMillis,
                format = config.timestampFormat,
                locale = locale,
                timeZone = timeZone,
            )
        } else {
            ""
        }

        return FormattedStampOverlay(
            customTag = customTag,
            surveyText = surveyText,
            revenueText = revenueText,
            coordsText = coordsText,
            addressLine1 = addr1,
            addressLine2 = addr2,
            addressCombined = addrCombined,
            metricsLine = metricsLine,
            timestampText = timestampText,
        )
    }
}
