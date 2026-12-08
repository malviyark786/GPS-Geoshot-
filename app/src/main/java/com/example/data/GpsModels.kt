package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

enum class StampStyle(val label: String, val subtitle: String) {
    FIELD_CARD("Field Overlay", "Seamless photo overlay with compass"),
    SURVEY_STRIP("Survey Overlay", "Full-width technical photo overlay"),
    MINIMAL_HUD("Minimal HUD", "Clean floating photo typography"),
    EXPEDITION_BADGE("Expedition", "Compact bottom-left photo overlay"),
}

enum class CoordinateFormat(val label: String) {
    DECIMAL("Decimal"),
    DMS("DMS (° ′ ″)"),
}

enum class UnitSystem(val label: String) {
    METRIC("Metric (m)"),
    IMPERIAL("Imperial (ft)"),
}

enum class TimestampFormat(val label: String, val pattern: String) {
    FULL_DAY_TZ("Day + TZ", "EEE, dd MMM yyyy • hh:mm:ss a z"),
    STANDARD_12H("12-Hour", "dd MMM yyyy • hh:mm:ss a"),
    STANDARD_24H("24-Hour", "dd MMM yyyy • HH:mm:ss"),
    ISO_UTC("ISO 8601", "yyyy-MM-dd HH:mm:ss z"),
}

enum class CameraFlashMode(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off"),
    ;

    fun next(): CameraFlashMode = when (this) {
        AUTO -> ON
        ON -> OFF
        OFF -> AUTO
    }
}

enum class SurveyLookupStatus {
    IDLE,
    LOOKING_UP,
    FOUND,
    NOT_AVAILABLE,
}

enum class SurveySearchRadius(val meters: Int, val label: String) {
    TIGHT(35, "35 m"),
    MEDIUM(100, "100 m"),
    WIDE(250, "250 m"),
}

enum class GpsSignalQuality(val filledBars: Int) {
    NO_PERMISSION(0),
    GPS_DISABLED(0),
    SEARCHING(0),
    POOR(1),
    FAIR(2),
    GOOD(3),
    EXCELLENT(4),
    ;

    val isOptimalForGeotagging: Boolean
        get() = this == EXCELLENT || this == GOOD
}

fun classifyGpsSignalQuality(
    hasLocationPermission: Boolean,
    hasFix: Boolean,
    accuracyMeters: Float?,
    isGpsEnabled: Boolean = true,
): GpsSignalQuality {
    if (!isGpsEnabled) return GpsSignalQuality.GPS_DISABLED
    if (!hasLocationPermission) return GpsSignalQuality.NO_PERMISSION
    if (!hasFix) return GpsSignalQuality.SEARCHING
    val acc = accuracyMeters?.takeIf { it.isFinite() && it >= 0f } ?: return GpsSignalQuality.FAIR
    return when {
        acc <= 8f -> GpsSignalQuality.EXCELLENT
        acc <= 15f -> GpsSignalQuality.GOOD
        acc <= 30f -> GpsSignalQuality.FAIR
        else -> GpsSignalQuality.POOR
    }
}

data class StampConfig(
    val style: StampStyle = StampStyle.FIELD_CARD,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DECIMAL,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val showCoordinates: Boolean = true,
    val showAddress: Boolean = true,
    val showAltitude: Boolean = true,
    val showCompass: Boolean = true,
    val showAccuracy: Boolean = true,
    val showTimestamp: Boolean = true,
    val timestampFormat: TimestampFormat = TimestampFormat.FULL_DAY_TZ,
    val showSurveyNumber: Boolean = true,
    val autoFetchSurveyNumber: Boolean = true,
    val surveyNumber: String = "",
    val surveySubDivision: String = "",
    val surveyVillageOverride: String = "",
    val surveySearchRadius: SurveySearchRadius = SurveySearchRadius.MEDIUM,
    val includePlotRefFallback: Boolean = true,
    val showRevenueDetails: Boolean = true,
    val customGisEndpoint: String = "",
    val showCustomTag: Boolean = false,
    val customTag: String = "",
)

data class GpsTelemetry(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val headingDegrees: Float = 0f,
    val hasCompassSensor: Boolean = false,
    val addressLine: String = "",
    val localityLine: String = "",
    val villageOrWard: String = "",
    val talukOrSubDistrict: String = "",
    val district: String = "",
    val state: String = "",
    val postalCode: String = "",
    val countryName: String = "",
    val plusCode: String = "",
    val autoSurveyNumber: String = "",
    val autoSurveyKind: String = "",
    val autoSurveySource: String = "",
    val surveyMethodsSummary: String = "",
    val surveyLookupStatus: SurveyLookupStatus = SurveyLookupStatus.IDLE,
    val timestampMillis: Long = System.currentTimeMillis(),
) {
    val hasFix: Boolean
        get() = latitude != null && longitude != null
}

fun resolveEffectiveSurveyNumber(telemetry: GpsTelemetry, config: StampConfig): String {
    if (!config.showSurveyNumber) return ""
    val manual = config.surveyNumber.trim()
    val subDiv = config.surveySubDivision.trim()
    if (manual.isNotEmpty()) {
        return if (subDiv.isNotEmpty() && !manual.contains("/")) {
            "$manual/$subDiv"
        } else {
            manual
        }
    }
    if (config.autoFetchSurveyNumber && telemetry.autoSurveyNumber.isNotBlank()) {
        val autoVal = telemetry.autoSurveyNumber.trim()
        return if (subDiv.isNotEmpty() && !autoVal.contains("/")) {
            "$autoVal/$subDiv"
        } else {
            autoVal
        }
    }
    return ""
}

fun resolveSurveyLabelPrefix(telemetry: GpsTelemetry, config: StampConfig): String {
    if (config.surveyNumber.isNotBlank()) return "SURVEY NO"
    return when (telemetry.autoSurveyKind.uppercase(Locale.US)) {
        "PLOT_REF", "PLOT / REF" -> "PLOT / REF"
        "PARCEL" -> "PARCEL NO"
        else -> "SURVEY NO"
    }
}

fun buildRevenueSummaryLine(telemetry: GpsTelemetry, config: StampConfig): String {
    if (!config.showRevenueDetails) return ""
    val village = config.surveyVillageOverride.trim().ifEmpty { telemetry.villageOrWard.trim() }
    val parts = buildList {
        if (village.isNotEmpty()) add(village)
        if (telemetry.talukOrSubDistrict.isNotBlank() &&
            !telemetry.talukOrSubDistrict.equals(village, ignoreCase = true)
        ) {
            add(telemetry.talukOrSubDistrict.trim())
        }
        if (telemetry.district.isNotBlank() &&
            !telemetry.district.equals(telemetry.talukOrSubDistrict, ignoreCase = true) &&
            !telemetry.district.equals(village, ignoreCase = true)
        ) {
            add(telemetry.district.trim())
        }
    }
    val areaText = parts.joinToString(", ")
    val plus = telemetry.plusCode.trim()
    return when {
        areaText.isNotEmpty() && plus.isNotEmpty() -> "REV: $areaText  •  $plus"
        areaText.isNotEmpty() -> "REV: $areaText"
        plus.isNotEmpty() -> "PLUS CODE: $plus"
        else -> ""
    }
}

fun buildOverlappedLocationLines(telemetry: GpsTelemetry, config: StampConfig): Pair<String, String> {
    if (!config.showAddress) return "" to ""
    val primary = listOf(telemetry.addressLine, telemetry.villageOrWard)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(Locale.US) }
        .joinToString(", ")

    val secondary = buildList {
        if (telemetry.localityLine.isNotBlank()) {
            add(telemetry.localityLine.trim())
        } else {
            if (telemetry.talukOrSubDistrict.isNotBlank()) add(telemetry.talukOrSubDistrict.trim())
            if (telemetry.district.isNotBlank()) add(telemetry.district.trim())
            if (telemetry.state.isNotBlank()) add(telemetry.state.trim())
        }
        if (telemetry.postalCode.isNotBlank() &&
            !telemetry.localityLine.contains(telemetry.postalCode.trim())
        ) {
            add("PIN ${telemetry.postalCode.trim()}")
        }
        if (telemetry.countryName.isNotBlank() &&
            !telemetry.localityLine.contains(telemetry.countryName.trim(), ignoreCase = true)
        ) {
            add(telemetry.countryName.trim())
        }
    }.distinctBy { it.lowercase(Locale.US) }.joinToString(", ")

    return if (primary.isNotEmpty() && secondary.isNotEmpty() && !secondary.equals(primary, ignoreCase = true)) {
        primary to secondary
    } else if (primary.isNotEmpty()) {
        primary to ""
    } else {
        secondary to ""
    }
}

object GeoFormatters {
    private const val OLC_ALPHABET = "23456789CFGHJMPQRVWX"
    private val COMPASS_DIRECTIONS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    private val UTC_TIME_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

    private val threadLocalFormatters = ThreadLocal.withInitial {
        HashMap<String, SimpleDateFormat>(8)
    }

    private fun getCachedFormatter(
        pattern: String,
        locale: Locale,
        timeZone: TimeZone,
    ): SimpleDateFormat {
        val cache = threadLocalFormatters.get()!!
        val key = "$pattern|${locale.toLanguageTag()}|${timeZone.id}"
        return cache.getOrPut(key) {
            SimpleDateFormat(pattern, locale).apply {
                this.timeZone = timeZone
            }
        }
    }

    /**
     * Encodes WGS84 latitude/longitude into a standard 10-character Open Location Code (Plus Code)
     * such as "7J4VQP5Q+8G" (~14m x 14m parcel precision). Works 100% offline.
     */
    fun encodePlusCode(latitude: Double?, longitude: Double?): String {
        if (latitude == null || longitude == null) return ""
        if (latitude.isNaN() || longitude.isNaN()) return ""

        var lat = min(90.0, kotlin.math.max(-90.0, latitude))
        if (lat == 90.0) lat -= 0.000125
        var lng = longitude
        while (lng < -180.0) lng += 360.0
        while (lng >= 180.0) lng -= 360.0

        var adjustedLat = lat + 90.0
        var adjustedLng = lng + 180.0

        val sb = StringBuilder(11)
        var resolution = 20.0
        for (pair in 0 until 5) {
            val latDigit = floor(adjustedLat / resolution).toInt().coerceIn(0, 19)
            val lngDigit = floor(adjustedLng / resolution).toInt().coerceIn(0, 19)
            adjustedLat -= latDigit * resolution
            adjustedLng -= lngDigit * resolution
            sb.append(OLC_ALPHABET[latDigit])
            sb.append(OLC_ALPHABET[lngDigit])
            if (pair == 3) sb.append('+')
            resolution /= 20.0
        }
        return sb.toString()
    }

    fun formatCoordinates(
        latitude: Double?,
        longitude: Double?,
        format: CoordinateFormat,
    ): String {
        if (latitude == null || longitude == null) return "WAIT FOR GPS FIX"
        return when (format) {
            CoordinateFormat.DECIMAL -> {
                val latDir = if (latitude >= 0) "N" else "S"
                val lonDir = if (longitude >= 0) "E" else "W"
                String.format(
                    Locale.US,
                    "%.6f° %s, %.6f° %s",
                    abs(latitude),
                    latDir,
                    abs(longitude),
                    lonDir,
                )
            }
            CoordinateFormat.DMS -> {
                "${toDms(latitude, isLat = true)}  ${toDms(longitude, isLat = false)}"
            }
        }
    }

    fun formatDecimalPair(latitude: Double?, longitude: Double?): String {
        if (latitude == null || longitude == null) return "—"
        return String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
    }

    fun toDms(coordinate: Double, isLat: Boolean): String {
        val hemisphere = when {
            isLat && coordinate >= 0 -> "N"
            isLat -> "S"
            coordinate >= 0 -> "E"
            else -> "W"
        }
        val absolute = abs(coordinate)
        val degrees = floor(absolute).toInt()
        val minutesFull = (absolute - degrees) * 60.0
        val minutes = floor(minutesFull).toInt()
        val seconds = (minutesFull - minutes) * 60.0
        return String.format(Locale.US, "%d°%02d'%04.1f\"%s", degrees, minutes, seconds, hemisphere)
    }

    fun formatAltitude(altitudeMeters: Double?, unitSystem: UnitSystem): String {
        if (altitudeMeters == null) return "—"
        return when (unitSystem) {
            UnitSystem.METRIC -> String.format(Locale.US, "%.1f m", altitudeMeters)
            UnitSystem.IMPERIAL -> String.format(Locale.US, "%.0f ft", altitudeMeters * 3.28084)
        }
    }

    fun formatAccuracy(accuracyMeters: Float?, unitSystem: UnitSystem): String {
        if (accuracyMeters == null) return "—"
        return when (unitSystem) {
            UnitSystem.METRIC -> String.format(Locale.US, "±%.1fm", accuracyMeters)
            UnitSystem.IMPERIAL -> String.format(Locale.US, "±%.0fft", accuracyMeters * 3.28084f)
        }
    }

    fun formatCompass(degrees: Float): String {
        val normalized = ((degrees % 360f) + 360f) % 360f
        val idx = ((normalized + 22.5f) / 45f).toInt() % 8
        return String.format(Locale.US, "%03d° %s", normalized.roundToInt() % 360, COMPASS_DIRECTIONS[idx])
    }

    fun formatTimestamp(
        millis: Long,
        format: TimestampFormat = TimestampFormat.FULL_DAY_TZ,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        return getCachedFormatter(format.pattern, locale, timeZone).format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        return getCachedFormatter("MMM dd, HH:mm", Locale.getDefault(), TimeZone.getDefault())
            .format(Date(millis))
    }

    fun formatExifDate(millis: Long): String {
        return getCachedFormatter("yyyy:MM:dd HH:mm:ss", Locale.US, TimeZone.getDefault())
            .format(Date(millis))
    }

    fun formatExifGpsDate(millis: Long): String {
        return getCachedFormatter("yyyy:MM:dd", Locale.US, UTC_TIME_ZONE).format(Date(millis))
    }

    fun formatExifGpsTime(millis: Long): String {
        val parts = getCachedFormatter("HH:mm:ss", Locale.US, UTC_TIME_ZONE)
            .format(Date(millis))
            .split(":")
        if (parts.size != 3) return "0/1,0/1,0/1"
        return "${parts[0].toInt()}/1,${parts[1].toInt()}/1,${parts[2].toInt()}/1"
    }

    fun formatExifCompassBearing(degrees: Float): String {
        val normalized = ((degrees % 360f) + 360f) % 360f
        val tenths = (normalized * 10f).roundToInt()
        return "$tenths/10"
    }

    fun toExifRationalDms(coordinate: Double): String {
        val absolute = abs(coordinate)
        val degrees = floor(absolute).toInt()
        val minutesFull = (absolute - degrees) * 60.0
        val minutes = floor(minutesFull).toInt()
        val seconds = ((minutesFull - minutes) * 60.0 * 10000.0).roundToInt()
        return "$degrees/1,$minutes/1,$seconds/10000"
    }
}
