package com.example.data

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class GallerySearchScope(val label: String) {
    ALL("All"),
    CITY("City"),
    REGION("Region"),
    COORDINATES("Coords"),
}

enum class CoordinateSearchRadius(val meters: Double, val label: String) {
    R_100M(100.0, "100 m"),
    R_500M(500.0, "500 m"),
    R_1KM(1_000.0, "1 km"),
    R_5KM(5_000.0, "5 km"),
    R_25KM(25_000.0, "25 km"),
}

enum class LocationFacetKind {
    CITY,
    REGION,
}

data class LocationFilterFacet(
    val name: String,
    val kind: LocationFacetKind,
    val count: Int,
)

data class CoordinateSearchFilter(
    val latitude: Double,
    val longitude: Double,
    val radius: CoordinateSearchRadius = CoordinateSearchRadius.R_1KM,
)

data class GallerySearchResult(
    val photos: List<GpsPhotoEntity>,
    val activeCoordinateCenter: CoordinateSearchFilter? = null,
    val distancesByPhotoId: Map<Long, Double> = emptyMap(),
)

object GallerySearchEngine {

    private const val EARTH_RADIUS_METERS = 6_371_000.0

    private val postalOnlyRegex = Regex("""^(?:PIN\s*)?[A-Z0-9-]{3,10}$""", RegexOption.IGNORE_CASE)
    private val hasDigitsRegex = Regex("""\d""")

    // Decimal coordinate pair: e.g. "12.9716, 77.5946", "37.7749 -122.4194", "12.97° N, 77.59° E"
    private val decimalPairRegex = Regex(
        """^\s*([NSns])?\s*([+-]?\d{1,2}(?:\.\d+)?)\s*°?\s*([NSns])?\s*[,;\s/]+\s*([EWew])?\s*([+-]?\d{1,3}(?:\.\d+)?)\s*°?\s*([EWew])?\s*$""",
    )

    // DMS coordinate pair: e.g. 12°58'17.8"N 77°35'40.6"E or 37°46'29"N, 122°25'10"W
    private val dmsPairRegex = Regex(
        """^\s*(\d{1,2})\s*°\s*(\d{1,2})\s*[′']\s*(\d{1,2}(?:\.\d+)?)\s*[″"]?\s*([NSns])\s*[,;\s]+\s*(\d{1,3})\s*°\s*(\d{1,2})\s*[′']\s*(\d{1,2}(?:\.\d+)?)\s*[″"]?\s*([EWew])\s*$""",
    )

    fun parseCoordinatePair(input: String): Pair<Double, Double>? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        dmsPairRegex.matchEntire(trimmed)?.let { match ->
            val latDeg = match.groupValues[1].toDoubleOrNull() ?: return null
            val latMin = match.groupValues[2].toDoubleOrNull() ?: return null
            val latSec = match.groupValues[3].toDoubleOrNull() ?: return null
            val latHem = match.groupValues[4].uppercase(Locale.US)

            val lngDeg = match.groupValues[5].toDoubleOrNull() ?: return null
            val lngMin = match.groupValues[6].toDoubleOrNull() ?: return null
            val lngSec = match.groupValues[7].toDoubleOrNull() ?: return null
            val lngHem = match.groupValues[8].uppercase(Locale.US)

            if (latMin >= 60.0 || latSec >= 60.0 || lngMin >= 60.0 || lngSec >= 60.0) return null
            var lat = latDeg + (latMin / 60.0) + (latSec / 3600.0)
            var lng = lngDeg + (lngMin / 60.0) + (lngSec / 3600.0)
            if (latHem == "S") lat = -lat
            if (lngHem == "W") lng = -lng
            if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                return lat to lng
            }
            return null
        }

        decimalPairRegex.matchEntire(trimmed)?.let { match ->
            val latPrefix = match.groupValues[1].uppercase(Locale.US)
            val latRaw = match.groupValues[2].toDoubleOrNull() ?: return null
            val latSuffix = match.groupValues[3].uppercase(Locale.US)

            val lngPrefix = match.groupValues[4].uppercase(Locale.US)
            val lngRaw = match.groupValues[5].toDoubleOrNull() ?: return null
            val lngSuffix = match.groupValues[6].uppercase(Locale.US)

            val latDir = latSuffix.ifEmpty { latPrefix }
            val lngDir = lngSuffix.ifEmpty { lngPrefix }

            val lat = when (latDir) {
                "S" -> -kotlin.math.abs(latRaw)
                "N" -> kotlin.math.abs(latRaw)
                else -> latRaw
            }
            val lng = when (lngDir) {
                "W" -> -kotlin.math.abs(lngRaw)
                "E" -> kotlin.math.abs(lngRaw)
                else -> lngRaw
            }

            if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                return lat to lng
            }
        }

        return null
    }

    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2.0).pow(2.0) +
            cos(radLat1) * cos(radLat2) * sin(dLon / 2.0).pow(2.0)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun formatDistance(distanceMeters: Double, unitSystem: UnitSystem = UnitSystem.METRIC): String {
        return when (unitSystem) {
            UnitSystem.METRIC -> {
                if (distanceMeters < 1_000.0) {
                    String.format(Locale.US, "%d m", distanceMeters.toInt())
                } else {
                    String.format(Locale.US, "%.1f km", distanceMeters / 1_000.0)
                }
            }
            UnitSystem.IMPERIAL -> {
                val feet = distanceMeters * 3.28084
                if (feet < 1_000.0) {
                    String.format(Locale.US, "%d ft", feet.toInt())
                } else {
                    String.format(Locale.US, "%.1f mi", distanceMeters / 1_609.344)
                }
            }
        }
    }

    fun parseCityAndRegionFromLocality(localityLine: String): Pair<String, String> {
        if (localityLine.isBlank()) return "" to ""
        val parts = localityLine
            .split(",")
            .map { it.trim() }
            .filter { segment ->
                segment.isNotEmpty() && !isPostalSegment(segment)
            }
        val city = parts.getOrNull(0).orEmpty()
        val region = parts.drop(1).joinToString(", ")
        return city to region
    }

    private fun isPostalSegment(segment: String): Boolean {
        val normalized = segment.trim()
        if (normalized.startsWith("PIN ", ignoreCase = true)) return true
        return hasDigitsRegex.containsMatchIn(normalized) && postalOnlyRegex.matches(normalized)
    }

    fun resolveCityAndRegion(photo: GpsPhotoEntity): Pair<String, String> {
        val (parsedCity, parsedRegion) = parseCityAndRegionFromLocality(photo.localityLine)
        val city = photo.city.trim().ifEmpty { parsedCity }
        val region = photo.region.trim().ifEmpty { parsedRegion }
        return city to region
    }

    fun resolveCityAndRegion(telemetry: GpsTelemetry): Pair<String, String> {
        val (parsedCity, parsedRegion) = parseCityAndRegionFromLocality(telemetry.localityLine)
        val city = telemetry.talukOrSubDistrict.trim()
            .ifEmpty { parsedCity }
            .ifEmpty { telemetry.district.trim() }
            .ifEmpty { telemetry.villageOrWard.trim() }
        val regionParts = listOf(
            telemetry.state.trim(),
            telemetry.countryName.trim(),
        ).filter { it.isNotEmpty() && !it.equals(city, ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.US) }
        val region = regionParts.joinToString(", ").ifEmpty { parsedRegion }
        return city to region
    }

    fun extractLocationFacets(
        photos: List<GpsPhotoEntity>,
        maxFacets: Int = 12,
    ): List<LocationFilterFacet> {
        if (photos.isEmpty()) return emptyList()
        val cityCounts = LinkedHashMap<String, Pair<String, Int>>()
        val regionCounts = LinkedHashMap<String, Pair<String, Int>>()

        for (photo in photos) {
            val (city, regionRaw) = resolveCityAndRegion(photo)
            if (city.isNotBlank()) {
                val key = city.lowercase(Locale.US)
                val existing = cityCounts[key]
                cityCounts[key] = (existing?.first ?: city) to ((existing?.second ?: 0) + 1)
            }
            val primaryRegion = regionRaw.substringBefore(",").trim()
            if (primaryRegion.isNotBlank() && !primaryRegion.equals(city, ignoreCase = true)) {
                val key = primaryRegion.lowercase(Locale.US)
                val existing = regionCounts[key]
                regionCounts[key] = (existing?.first ?: primaryRegion) to ((existing?.second ?: 0) + 1)
            }
        }

        val cities = cityCounts.values.map { (name, count) ->
            LocationFilterFacet(name = name, kind = LocationFacetKind.CITY, count = count)
        }
        val regions = regionCounts.values.map { (name, count) ->
            LocationFilterFacet(name = name, kind = LocationFacetKind.REGION, count = count)
        }

        return (cities + regions)
            .sortedWith(
                compareByDescending<LocationFilterFacet> { it.count }
                    .thenBy { it.kind.ordinal }
                    .thenBy { it.name.lowercase(Locale.US) },
            )
            .take(maxFacets)
    }

    fun searchAndFilter(
        photos: List<GpsPhotoEntity>,
        query: String,
        scope: GallerySearchScope,
        selectedLocationFacet: LocationFilterFacet? = null,
        explicitCoordinateFilter: CoordinateSearchFilter? = null,
        defaultCoordinateRadius: CoordinateSearchRadius = CoordinateSearchRadius.R_1KM,
    ): GallerySearchResult {
        var working = photos

        // 1. Apply quick City / Region chip facet if selected
        if (selectedLocationFacet != null) {
            working = working.filter { photo ->
                matchesLocationFacet(photo, selectedLocationFacet)
            }
        }

        // 2. Determine coordinate filter (explicit panel takes precedence, else inline lat/lng query)
        val trimmedQuery = query.trim()
        val inlineCoordPair = if (explicitCoordinateFilter == null &&
            (scope == GallerySearchScope.ALL || scope == GallerySearchScope.COORDINATES)
        ) {
            parseCoordinatePair(trimmedQuery)
        } else {
            null
        }

        val activeCoordFilter: CoordinateSearchFilter? = explicitCoordinateFilter
            ?: inlineCoordPair?.let { (lat, lng) ->
                CoordinateSearchFilter(
                    latitude = lat,
                    longitude = lng,
                    radius = defaultCoordinateRadius,
                )
            }

        val distances = HashMap<Long, Double>()

        if (activeCoordFilter != null) {
            working = working.mapNotNull { photo ->
                val lat = photo.latitude ?: return@mapNotNull null
                val lng = photo.longitude ?: return@mapNotNull null
                val dist = haversineDistanceMeters(
                    activeCoordFilter.latitude,
                    activeCoordFilter.longitude,
                    lat,
                    lng,
                )
                if (dist <= activeCoordFilter.radius.meters) {
                    distances[photo.id] = dist
                    photo to dist
                } else {
                    null
                }
            }.sortedBy { it.second }.map { it.first }
        }

        // 3. Apply text query (skip if the entire query was already consumed as an inline coordinate pair)
        val shouldApplyTextQuery = trimmedQuery.isNotEmpty() && inlineCoordPair == null
        if (shouldApplyTextQuery) {
            working = working.filter { photo ->
                matchesTextQuery(photo = photo, query = trimmedQuery, scope = scope)
            }
        }

        return GallerySearchResult(
            photos = working,
            activeCoordinateCenter = activeCoordFilter,
            distancesByPhotoId = distances,
        )
    }

    private fun matchesLocationFacet(
        photo: GpsPhotoEntity,
        facet: LocationFilterFacet,
    ): Boolean {
        val (city, region) = resolveCityAndRegion(photo)
        return when (facet.kind) {
            LocationFacetKind.CITY -> {
                city.equals(facet.name, ignoreCase = true) ||
                    photo.localityLine.contains(facet.name, ignoreCase = true)
            }
            LocationFacetKind.REGION -> {
                region.contains(facet.name, ignoreCase = true) ||
                    photo.localityLine.contains(facet.name, ignoreCase = true)
            }
        }
    }

    private fun matchesTextQuery(
        photo: GpsPhotoEntity,
        query: String,
        scope: GallerySearchScope,
    ): Boolean {
        val (city, region) = resolveCityAndRegion(photo)
        val tokens = query
            .split(Regex("""[\s,]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true

        val searchableCorpus: String = when (scope) {
            GallerySearchScope.CITY -> listOf(
                city,
                photo.addressLine,
                parseCityAndRegionFromLocality(photo.localityLine).first,
            ).joinToString(" ")

            GallerySearchScope.REGION -> listOf(
                region,
                photo.localityLine,
            ).joinToString(" ")

            GallerySearchScope.COORDINATES -> buildCoordinateCorpus(photo)

            GallerySearchScope.ALL -> listOf(
                city,
                region,
                photo.localityLine,
                photo.addressLine,
                photo.surveyNumber,
                photo.note,
                photo.displayName,
                buildCoordinateCorpus(photo),
            ).joinToString(" ")
        }

        val lowerCorpus = searchableCorpus.lowercase(Locale.US)
        if (lowerCorpus.contains(query.lowercase(Locale.US))) return true
        return tokens.all { token -> lowerCorpus.contains(token.lowercase(Locale.US)) }
    }

    private fun buildCoordinateCorpus(photo: GpsPhotoEntity): String {
        val lat = photo.latitude ?: return ""
        val lng = photo.longitude ?: return ""
        val decimalPair = GeoFormatters.formatDecimalPair(lat, lng)
        val formattedDecimal = GeoFormatters.formatCoordinates(lat, lng, CoordinateFormat.DECIMAL)
        val formattedDms = GeoFormatters.formatCoordinates(lat, lng, CoordinateFormat.DMS)
        val plusCode = GeoFormatters.encodePlusCode(lat, lng)
        return "$lat $lng $decimalPair $formattedDecimal $formattedDms $plusCode"
    }
}
