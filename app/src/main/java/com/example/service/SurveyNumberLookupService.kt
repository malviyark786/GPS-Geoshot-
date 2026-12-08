package com.example.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class SurveyLookupParams(
    val latitude: Double,
    val longitude: Double,
    val stateHint: String = "",
    val districtHint: String = "",
    val talukHint: String = "",
    val villageHint: String = "",
    val postalCodeHint: String = "",
    val searchRadiusMeters: Int = 100,
    val includePlotRefFallback: Boolean = true,
    val customGisEndpoint: String = "",
)

data class SurveyLookupResult(
    val surveyNumber: String = "",
    val surveyKind: String = "SURVEY NO",
    val source: String = "",
    val streetAddress: String = "",
    val villageOrWard: String = "",
    val talukOrSubDistrict: String = "",
    val district: String = "",
    val state: String = "",
    val postalCode: String = "",
    val countryName: String = "",
    val methodsChecked: Int = 0,
    val checkedMethodNames: List<String> = emptyList(),
) {
    val hasSurveyNumber: Boolean
        get() = surveyNumber.isNotBlank()

    val hasAnyLocationDetail: Boolean
        get() = streetAddress.isNotBlank() ||
            villageOrWard.isNotBlank() ||
            talukOrSubDistrict.isNotBlank() ||
            district.isNotBlank() ||
            state.isNotBlank()
}

data class StateLandPortal(
    val portalName: String,
    val url: String,
)

object StateLandRecordPortalHelper {
    fun resolvePortal(stateName: String, lat: Double?, lng: Double?): StateLandPortal {
        val normalized = stateName.trim().lowercase(Locale.US)
        return when {
            normalized.contains("karnataka") ->
                StateLandPortal("Karnataka Dishank / Bhoomi", "https://landrecords.karnataka.gov.in/")
            normalized.contains("maharashtra") ->
                StateLandPortal("Maharashtra Mahabhulekh / BhuNaksha", "https://mahabhunakasha.mahabhumi.gov.in/")
            normalized.contains("telangana") ->
                StateLandPortal("Telangana Bhu Bharati / Dharani", "https://bhubharati.telangana.gov.in/")
            normalized.contains("andhra") ->
                StateLandPortal("Andhra Pradesh MeeBhoomi", "https://meebhoomi.ap.gov.in/")
            normalized.contains("tamil") ->
                StateLandPortal("Tamil Nadu TamilNilam", "https://eservices.tn.gov.in/")
            normalized.contains("kerala") ->
                StateLandPortal("Kerala Ente Bhoomi", "https://entebhoomi.kerala.gov.in/")
            normalized.contains("gujarat") ->
                StateLandPortal("Gujarat AnyRoR", "https://anyror.gujarat.gov.in/")
            normalized.contains("rajasthan") ->
                StateLandPortal("Rajasthan Apna Khata / BhuNaksha", "https://bhunaksha.rajasthan.gov.in/")
            normalized.contains("uttar pradesh") ->
                StateLandPortal("UP Bhulekh / BhuNaksha", "https://upbhunaksha.gov.in/")
            normalized.contains("madhya pradesh") ->
                StateLandPortal("MP Bhulekh", "https://mpbhulekh.gov.in/")
            normalized.contains("bihar") ->
                StateLandPortal("Bihar Bhu-Naksha", "https://bhunaksha.bihar.gov.in/")
            normalized.contains("odisha") || normalized.contains("orissa") ->
                StateLandPortal("Odisha Bhulekh", "https://bhulekh.ori.nic.in/")
            normalized.contains("west bengal") ->
                StateLandPortal("West Bengal Banglarbhumi", "https://banglarbhumi.gov.in/")
            normalized.contains("punjab") ->
                StateLandPortal("Punjab Jamabandi", "https://jamabandi.punjab.gov.in/")
            normalized.contains("haryana") ->
                StateLandPortal("Haryana Jamabandi", "https://jamabandi.nic.in/")
            normalized.contains("chhattisgarh") ->
                StateLandPortal("Chhattisgarh BhuNaksha", "https://bhunaksha.cg.nic.in/")
            normalized.contains("jharkhand") ->
                StateLandPortal("Jharkhand Jharbhoomi", "https://jharbhoomi.jharkhand.gov.in/")
            normalized.contains("assam") ->
                StateLandPortal("Assam Dharitree", "https://revenueassam.nic.in/")
            else -> {
                val bhuvanUrl = if (lat != null && lng != null) {
                    String.format(Locale.US, "https://bhuvan-app1.nrsc.gov.in/bhuvan2d/bhuvan/bhuvan2d.php?lat=%.6f&lon=%.6f", lat, lng)
                } else {
                    "https://bhuvan-app1.nrsc.gov.in/bhuvan2d/bhuvan/bhuvan2d.php"
                }
                StateLandPortal("ISRO Bhuvan Cadastral Portal", bhuvanUrl)
            }
        }
    }
}

/**
 * Multi-method online Survey Number & Revenue Location lookup engine.
 * Combines 6 real public GIS / Reverse-Geocoding methods with enriched location parameters:
 *  1. BigDataCloud Administrative Subdivision API (State / District / Taluk / Village / PIN)
 *  2. OpenStreetMap Nominatim Deep Reverse + Extratags (cadastral tags, plot/block/house ref, address)
 *  3. Photon (Komoot) Spatial Reverse API (radius-aware nearby plot/housenumber/locality search)
 *  4. ISRO Bhuvan State-Aware Multi-Layer Cadastral WMS GetFeatureInfo (JSON + GML/XML + Text)
 *  5. OpenStreetMap Overpass Multi-Radius Cadastral & Plot Query (multiple mirrors, expanding radius)
 *  6. Optional Custom State/Municipal GIS Endpoint (ArcGIS MapServer /identify or OGC WMS GetFeatureInfo)
 */
class SurveyNumberLookupService {

    private data class CachedSurveyEntry(
        val result: SurveyLookupResult,
        val cachedAtMs: Long,
    )

    private val cacheLock = Any()
    private val lookupCache = object : LinkedHashMap<String, CachedSurveyEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSurveyEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(11, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(5, 2, TimeUnit.MINUTES))
        .followRedirects(true)
        .build()

    private val primarySurveyKeys = listOf(
        "survey_no",
        "sy_no",
        "surveyno",
        "survey_num",
        "survey_number",
        "survey",
        "khasra_no",
        "khasrano",
        "khasra",
        "gat_no",
        "gut_no",
        "hissa_no",
        "cts_no",
        "rs_no",
        "ts_no",
        "dag_no",
        "khata_no",
        "patta_no",
        "ulpin",
        "kide",
        "p_no",
        "parcel_no",
        "parcel_id",
        "parcel",
        "ref:parcel",
        "ref:cadastre",
        "ref:survey",
        "cadastre",
        "cadastral",
    )

    private val plotFallbackKeys = listOf(
        "plot_no",
        "plotno",
        "plot_number",
        "plot",
        "addr:plot",
        "lot_number",
        "lot",
        "addr:housenumber",
        "house_number",
        "housenumber",
        "addr:unit",
        "block",
        "allotments",
        "building:ref",
        "ref",
    )

    private val villageAttributeKeys = listOf(
        "village_name",
        "vill_name",
        "village",
        "gram_panchayat",
        "panchayat",
        "ward",
        "suburb",
        "hamlet",
    )

    private val talukAttributeKeys = listOf(
        "taluk_name",
        "taluk",
        "tehsil",
        "mandal",
        "hobli",
        "block_name",
        "subdistrict",
        "sub_dist",
    )

    private val districtAttributeKeys = listOf(
        "dist_name",
        "district_name",
        "district",
    )

    private val stateBhuvanCodeMap = mapOf(
        "karnataka" to "ka",
        "maharashtra" to "mh",
        "tamil nadu" to "tn",
        "andhra pradesh" to "ap",
        "telangana" to "ts",
        "kerala" to "kl",
        "gujarat" to "gj",
        "rajasthan" to "rj",
        "madhya pradesh" to "mp",
        "uttar pradesh" to "up",
        "haryana" to "hr",
        "punjab" to "pb",
        "west bengal" to "wb",
        "odisha" to "or",
        "orissa" to "or",
        "bihar" to "br",
        "chhattisgarh" to "cg",
        "jharkhand" to "jh",
        "assam" to "as",
        "uttarakhand" to "uk",
        "himachal pradesh" to "hp",
        "goa" to "ga",
        "delhi" to "dl",
    )

    suspend fun lookupSurveyDetails(params: SurveyLookupParams): SurveyLookupResult =
        withContext(Dispatchers.IO) {
            val cacheKey = buildCacheKey(params)
            val nowMs = System.currentTimeMillis()
            synchronized(cacheLock) {
                val cached = lookupCache[cacheKey]
                if (cached != null && (nowMs - cached.cachedAtMs) < CACHE_TTL_MS) {
                    return@withContext cached.result
                }
            }

            coroutineScope {
                val checkedMethods = mutableListOf<String>()

                // Phase 1: Run fast administrative & reverse-geocoding methods in parallel
                // to harvest State, District, Taluk, Village, PIN, street address, and OSM parcel/plot tags.
                val bigDataDeferred = async { queryBigDataCloudAdmin(params.latitude, params.longitude) }
                val nominatimDeferred = async {
                    queryNominatimDeep(
                        lat = params.latitude,
                        lng = params.longitude,
                        includePlotFallback = params.includePlotRefFallback,
                    )
                }
                val photonDeferred = async {
                    queryPhotonSpatial(
                        lat = params.latitude,
                        lng = params.longitude,
                        radiusMeters = params.searchRadiusMeters,
                        includePlotFallback = params.includePlotRefFallback,
                    )
                }

                val bigData = bigDataDeferred.await()
                checkedMethods.add("BigDataCloud Admin")
                val nominatim = nominatimDeferred.await()
                checkedMethods.add("Nominatim Reverse")
                val photon = photonDeferred.await()
                checkedMethods.add("Photon Spatial")

                // Merge best administrative location parameters for Phase 2 queries & photo overlap
                val mergedState = firstNonBlank(params.stateHint, nominatim?.state, bigData?.state, photon?.state)
                val mergedDistrict = firstNonBlank(params.districtHint, nominatim?.district, bigData?.district, photon?.district)
                val mergedTaluk = firstNonBlank(params.talukHint, nominatim?.talukOrSubDistrict, bigData?.talukOrSubDistrict, photon?.talukOrSubDistrict)
                val mergedVillage = firstNonBlank(params.villageHint, nominatim?.villageOrWard, bigData?.villageOrWard, photon?.villageOrWard)
                val mergedPin = firstNonBlank(params.postalCodeHint, nominatim?.postalCode, bigData?.postalCode, photon?.postalCode)
                val mergedCountry = firstNonBlank(nominatim?.countryName, bigData?.countryName, photon?.countryName)
                val mergedStreet = firstNonBlank(nominatim?.streetAddress, photon?.streetAddress, bigData?.streetAddress)

                // Short-circuit heavy Phase 2 GIS queries when Phase 1 already found an official cadastral survey number
                // and no custom GIS endpoint is configured.
                val phase1OfficialSurvey = nominatim?.takeIf {
                    it.hasSurveyNumber && it.surveyKind == "SURVEY NO"
                }
                val shouldSkipPhase2 = phase1OfficialSurvey != null && params.customGisEndpoint.isBlank()

                var customResult: SurveyLookupResult? = null
                var bhuvanResult: SurveyLookupResult? = null
                var overpassResult: SurveyLookupResult? = null

                if (!shouldSkipPhase2) {
                    // Phase 2: Query cadastral polygon GIS services in parallel using enriched parameters
                    val inIndia = params.latitude in 6.0..38.0 && params.longitude in 67.0..98.0
                    val bhuvanDeferred = if (inIndia) {
                        async {
                            queryBhuvanMultiLayerWms(
                                lat = params.latitude,
                                lng = params.longitude,
                                stateName = mergedState,
                                radiusMeters = params.searchRadiusMeters,
                            )
                        }
                    } else {
                        null
                    }

                    val overpassDeferred = async {
                        queryOverpassMultiRadius(
                            lat = params.latitude,
                            lng = params.longitude,
                            radiusMeters = params.searchRadiusMeters,
                            includePlotFallback = params.includePlotRefFallback,
                        )
                    }

                    val customDeferred = if (params.customGisEndpoint.isNotBlank()) {
                        async {
                            queryCustomGisEndpoint(
                                endpointUrl = params.customGisEndpoint.trim(),
                                lat = params.latitude,
                                lng = params.longitude,
                            )
                        }
                    } else {
                        null
                    }

                    customResult = customDeferred?.await()
                    if (customDeferred != null) checkedMethods.add("Custom GIS")

                    bhuvanResult = bhuvanDeferred?.await()
                    if (bhuvanDeferred != null) checkedMethods.add("Bhuvan Cadastral")

                    overpassResult = overpassDeferred.await()
                    checkedMethods.add("OSM Overpass")
                }

                // Priority order for survey number:
                // 1. Custom GIS -> 2. Bhuvan Cadastral -> 3. Overpass Cadastral -> 4. Nominatim Cadastral
                // -> 5. Overpass/Nominatim/Photon Plot/House Ref (if enabled)
                val officialCandidates = listOfNotNull(
                    customResult?.takeIf { it.hasSurveyNumber },
                    bhuvanResult?.takeIf { it.hasSurveyNumber },
                    overpassResult?.takeIf { it.hasSurveyNumber && it.surveyKind == "SURVEY NO" },
                    phase1OfficialSurvey,
                )
                val fallbackCandidates = if (params.includePlotRefFallback) {
                    listOfNotNull(
                        overpassResult?.takeIf { it.hasSurveyNumber },
                        nominatim?.takeIf { it.hasSurveyNumber },
                        photon?.takeIf { it.hasSurveyNumber },
                    )
                } else {
                    emptyList()
                }
                val winner = officialCandidates.firstOrNull() ?: fallbackCandidates.firstOrNull()

                val finalResult = SurveyLookupResult(
                    surveyNumber = winner?.surveyNumber.orEmpty(),
                    surveyKind = winner?.surveyKind.orEmpty().ifBlank { "SURVEY NO" },
                    source = winner?.source.orEmpty(),
                    streetAddress = firstNonBlank(mergedStreet, overpassResult?.streetAddress),
                    villageOrWard = firstNonBlank(
                        bhuvanResult?.villageOrWard,
                        customResult?.villageOrWard,
                        mergedVillage,
                        overpassResult?.villageOrWard,
                    ),
                    talukOrSubDistrict = firstNonBlank(
                        bhuvanResult?.talukOrSubDistrict,
                        customResult?.talukOrSubDistrict,
                        mergedTaluk,
                        overpassResult?.talukOrSubDistrict,
                    ),
                    district = firstNonBlank(
                        bhuvanResult?.district,
                        customResult?.district,
                        mergedDistrict,
                        overpassResult?.district,
                    ),
                    state = mergedState,
                    postalCode = mergedPin,
                    countryName = mergedCountry,
                    methodsChecked = checkedMethods.size,
                    checkedMethodNames = checkedMethods,
                )
                if (finalResult.hasSurveyNumber || finalResult.hasAnyLocationDetail) {
                    synchronized(cacheLock) {
                        lookupCache[cacheKey] = CachedSurveyEntry(
                            result = finalResult,
                            cachedAtMs = System.currentTimeMillis(),
                        )
                    }
                }
                finalResult
            }
        }

    private fun buildCacheKey(params: SurveyLookupParams): String {
        // ~11m spatial bucket (4 decimal places) avoids redundant GIS calls at the same location
        val latBucket = (params.latitude * 10_000.0).roundToInt()
        val lngBucket = (params.longitude * 10_000.0).roundToInt()
        return "$latBucket|$lngBucket|${params.searchRadiusMeters}|${params.includePlotRefFallback}|${params.customGisEndpoint.trim()}"
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 64
        private const val CACHE_TTL_MS = 10 * 60 * 1000L
    }

    // Method 1: BigDataCloud Reverse Geocode Administrative Subdivision Lookup (free, no key)
    private fun queryBigDataCloudAdmin(lat: Double, lng: Double): SurveyLookupResult? {
        val url = String.format(
            Locale.US,
            "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.6f&longitude=%.6f&localityLanguage=en",
            lat,
            lng,
        )
        val body = executeGet(url) ?: return null
        return runCatching {
            val root = JSONObject(body)
            val state = root.optString("principalSubdivision", "").trim()
            val country = root.optString("countryName", "").trim()
            val postcode = root.optString("postcode", "").trim()
            val locality = root.optString("locality", "").trim()
            val city = root.optString("city", "").trim()

            var district = ""
            var taluk = ""
            var village = ""

            val adminArr = root.optJSONObject("localityInfo")?.optJSONArray("administrative")
            if (adminArr != null) {
                for (i in 0 until adminArr.length()) {
                    val item = adminArr.optJSONObject(i) ?: continue
                    val level = item.optInt("adminLevel", -1)
                    val name = item.optString("name", "").trim()
                    if (name.isEmpty()) continue
                    when (level) {
                        5 -> if (district.isEmpty()) district = name
                        6 -> if (taluk.isEmpty()) taluk = name
                        7, 8, 9, 10 -> if (village.isEmpty()) village = name
                    }
                }
            }

            SurveyLookupResult(
                source = "BigDataCloud Admin",
                villageOrWard = firstNonBlank(village, locality),
                talukOrSubDistrict = firstNonBlank(taluk, city.takeIf { !it.equals(district, ignoreCase = true) }),
                district = firstNonBlank(district, city),
                state = state,
                postalCode = postcode,
                countryName = country,
            )
        }.getOrNull()
    }

    // Method 2: OpenStreetMap Nominatim Deep Reverse + Extratags
    private fun queryNominatimDeep(
        lat: Double,
        lng: Double,
        includePlotFallback: Boolean,
    ): SurveyLookupResult? {
        val url = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=18&extratags=1&addressdetails=1&namedetails=1",
            lat,
            lng,
        )
        val body = executeGet(url) ?: return null
        return runCatching {
            val root = JSONObject(body)
            val extraTags = root.optJSONObject("extratags")
            val address = root.optJSONObject("address")

            val primaryFromExtra = extraTags?.let { extractBestValue(it, primarySurveyKeys) }
            val primaryFromAddr = address?.let { extractBestValue(it, primarySurveyKeys) }

            val fallbackFromExtra = if (includePlotFallback) {
                extraTags?.let { extractBestValue(it, plotFallbackKeys) }
            } else {
                null
            }
            val fallbackFromAddr = if (includePlotFallback) {
                address?.let {
                    extractBestValue(
                        it,
                        listOf("plot", "parcel", "house_number", "allotments", "block", "quarter"),
                    )
                }
            } else {
                null
            }

            val surveyVal = firstNonBlank(primaryFromExtra, primaryFromAddr, fallbackFromExtra, fallbackFromAddr)
            val isOfficial = !primaryFromExtra.isNullOrBlank() || !primaryFromAddr.isNullOrBlank()

            val houseNum = address?.optString("house_number", "")?.trim().orEmpty()
            val road = firstNonBlank(
                address?.optString("road"),
                address?.optString("neighbourhood"),
                address?.optString("residential"),
                root.optString("name"),
            )
            val street = listOf(houseNum, road).filter { it.isNotBlank() }.joinToString(" ")

            val village = firstNonBlank(
                address?.optString("village"),
                address?.optString("hamlet"),
                address?.optString("suburb"),
                address?.optString("town"),
                address?.optString("city_district"),
            )
            val taluk = firstNonBlank(
                address?.optString("county"),
                address?.optString("municipality"),
                address?.optString("city"),
            )
            val district = firstNonBlank(
                address?.optString("state_district"),
                address?.optString("district"),
                address?.optString("city"),
            )
            val state = address?.optString("state", "")?.trim().orEmpty()
            val postcode = address?.optString("postcode", "")?.trim().orEmpty()
            val country = address?.optString("country", "")?.trim().orEmpty()

            SurveyLookupResult(
                surveyNumber = surveyVal,
                surveyKind = if (isOfficial) "SURVEY NO" else "PLOT / REF",
                source = if (surveyVal.isNotBlank()) "OSM Nominatim" else "",
                streetAddress = street,
                villageOrWard = village,
                talukOrSubDistrict = taluk,
                district = district,
                state = state,
                postalCode = postcode,
                countryName = country,
            )
        }.getOrNull()
    }

    // Method 3: Photon (Komoot) Spatial Reverse Lookup with configurable search radius
    private fun queryPhotonSpatial(
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        includePlotFallback: Boolean,
    ): SurveyLookupResult? {
        val radiusKm = (radiusMeters / 1000.0).coerceIn(0.05, 0.35)
        val url = String.format(
            Locale.US,
            "https://photon.komoot.io/reverse?lat=%.6f&lon=%.6f&radius=%.3f&limit=6",
            lat,
            lng,
            radiusKm,
        )
        val body = executeGet(url) ?: return null
        return runCatching {
            val root = JSONObject(body)
            val features = root.optJSONArray("features") ?: return null
            var bestSurvey = ""
            var street = ""
            var village = ""
            var district = ""
            var state = ""
            var postcode = ""
            var country = ""

            for (i in 0 until features.length()) {
                val props = features.optJSONObject(i)?.optJSONObject("properties") ?: continue
                if (bestSurvey.isEmpty() && includePlotFallback) {
                    val candidate = extractBestValue(
                        props,
                        listOf("housenumber", "plot", "parcel", "ref"),
                    )
                    if (!candidate.isNullOrBlank()) {
                        bestSurvey = candidate
                    }
                }
                if (street.isEmpty()) {
                    val s = firstNonBlank(props.optString("street"), props.optString("name"))
                    val h = props.optString("housenumber", "").trim()
                    street = listOf(h, s).filter { it.isNotBlank() }.joinToString(" ")
                }
                if (village.isEmpty()) {
                    village = firstNonBlank(props.optString("locality"), props.optString("district"))
                }
                if (district.isEmpty()) {
                    district = firstNonBlank(props.optString("county"), props.optString("city"))
                }
                if (state.isEmpty()) state = props.optString("state", "").trim()
                if (postcode.isEmpty()) postcode = props.optString("postcode", "").trim()
                if (country.isEmpty()) country = props.optString("country", "").trim()
            }

            SurveyLookupResult(
                surveyNumber = bestSurvey,
                surveyKind = "PLOT / REF",
                source = if (bestSurvey.isNotBlank()) "Photon Spatial" else "",
                streetAddress = street,
                villageOrWard = village,
                district = district,
                state = state,
                postalCode = postcode,
                countryName = country,
            )
        }.getOrNull()
    }

    // Method 4: ISRO Bhuvan State-Aware Multi-Layer Cadastral WMS (JSON + GML/XML + Text)
    private fun queryBhuvanMultiLayerWms(
        lat: Double,
        lng: Double,
        stateName: String,
        radiusMeters: Int,
    ): SurveyLookupResult? {
        val delta = (radiusMeters / 111_000.0).coerceIn(0.0005, 0.0025)
        val minX = lng - delta
        val minY = lat - delta
        val maxX = lng + delta
        val maxY = lat + delta
        val bbox111 = String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", minX, minY, maxX, maxY)
        val bbox130 = String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", minY, minX, maxY, maxX)

        val stateCode = stateBhuvanCodeMap.entries
            .firstOrNull { stateName.lowercase(Locale.US).contains(it.key) }
            ?.value

        val layerCandidates = buildList {
            if (stateCode != null) {
                add("cadastral:cadastral_$stateCode")
                add("sisdp:cadastral_$stateCode")
            }
            add("cadastral:cadastral_india")
        }

        val endpoints = listOf(
            "https://bhuvan-vec1.nrsc.gov.in/bhuvan/wms",
            "https://bhuvan-vec2.nrsc.gov.in/bhuvan/wms",
        )

        for (layer in layerCandidates) {
            for (baseUrl in endpoints) {
                val url111 = "$baseUrl?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetFeatureInfo" +
                    "&LAYERS=$layer&QUERY_LAYERS=$layer" +
                    "&STYLES=&SRS=EPSG:4326&BBOX=$bbox111&WIDTH=101&HEIGHT=101&X=50&Y=50" +
                    "&INFO_FORMAT=application/json&FEATURE_COUNT=5"

                val body111 = executeGet(url111)
                if (body111 != null) {
                    parseWmsOrGeoJsonBody(body111, sourceName = "Bhuvan Cadastral ($layer)")
                        ?.let { return it }
                }

                // Fallback to WMS 1.3.0 text/plain if JSON isn't enabled on that state workspace
                val url130 = "$baseUrl?SERVICE=WMS&VERSION=1.3.0&REQUEST=GetFeatureInfo" +
                    "&LAYERS=$layer&QUERY_LAYERS=$layer" +
                    "&STYLES=&CRS=EPSG:4326&BBOX=$bbox130&WIDTH=101&HEIGHT=101&I=50&J=50" +
                    "&INFO_FORMAT=text/plain&FEATURE_COUNT=5"

                val body130 = executeGet(url130)
                if (body130 != null) {
                    parseWmsOrGeoJsonBody(body130, sourceName = "Bhuvan Cadastral ($layer)")
                        ?.let { return it }
                }
            }
        }
        return null
    }

    // Method 5: OpenStreetMap Overpass Multi-Radius Cadastral, Plot & Admin Boundary Query
    private fun queryOverpassMultiRadius(
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        includePlotFallback: Boolean,
    ): SurveyLookupResult? {
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lngStr = String.format(Locale.US, "%.6f", lng)
        val searchRadius = radiusMeters.coerceIn(35, 250)

        val primaryRegex = "^(survey_number|survey_no|sy_no|khasra|khasra_no|gat_no|gut_no|parcel|parcel_id|cadastre|cadastral|ref:parcel|ref:cadastre|ref:survey|ulpin)$"
        val plotClause = if (includePlotFallback) {
            """
              nwr(around:$searchRadius,$latStr,$lngStr)[~"^(plot_number|plot_no|addr:plot|lot_number|addr:housenumber|building:ref)$"~"."];
            """.trimIndent()
        } else {
            ""
        }

        val query = """
            [out:json][timeout:8];
            (
              is_in($latStr,$lngStr)->.a;
              way(pivot.a)[~"$primaryRegex"~"."];
              relation(pivot.a)[~"$primaryRegex"~"."];
              nwr(around:$searchRadius,$latStr,$lngStr)[~"$primaryRegex"~"."];
              $plotClause
            );
            out tags 8;
        """.trimIndent()

        val encoded = URLEncoder.encode(query, "UTF-8")
        val mirrors = listOf(
            "https://overpass-api.de/api/interpreter?data=$encoded",
            "https://overpass.kumi.systems/api/interpreter?data=$encoded",
        )

        var body: String? = null
        for (url in mirrors) {
            body = executeGet(url)
            if (body != null && body.trimStart().startsWith("{")) break
        }
        val responseBody = body ?: return null

        return runCatching {
            val root = JSONObject(responseBody)
            val elements: JSONArray = root.optJSONArray("elements") ?: return null
            var fallbackPlot: SurveyLookupResult? = null

            for (i in 0 until elements.length()) {
                val tags = elements.optJSONObject(i)?.optJSONObject("tags") ?: continue
                val official = extractBestValue(tags, primarySurveyKeys)
                if (official != null) {
                    return SurveyLookupResult(
                        surveyNumber = official,
                        surveyKind = "SURVEY NO",
                        source = "OSM Overpass Cadastral",
                        villageOrWard = extractBestValue(tags, villageAttributeKeys).orEmpty(),
                        talukOrSubDistrict = extractBestValue(tags, talukAttributeKeys).orEmpty(),
                        district = extractBestValue(tags, districtAttributeKeys).orEmpty(),
                    )
                }
                if (includePlotFallback && fallbackPlot == null) {
                    val plot = extractBestValue(tags, plotFallbackKeys)
                    if (plot != null) {
                        fallbackPlot = SurveyLookupResult(
                            surveyNumber = plot,
                            surveyKind = "PLOT / REF",
                            source = "OSM Overpass Plot",
                            streetAddress = tags.optString("addr:street", "").trim(),
                            villageOrWard = extractBestValue(tags, villageAttributeKeys).orEmpty(),
                        )
                    }
                }
            }
            fallbackPlot
        }.getOrNull()
    }

    // Method 6: Custom / State GIS Endpoint (supports ArcGIS MapServer /identify and OGC WMS)
    private fun queryCustomGisEndpoint(
        endpointUrl: String,
        lat: Double,
        lng: Double,
    ): SurveyLookupResult? {
        if (!endpointUrl.startsWith("https://", ignoreCase = true) &&
            !endpointUrl.startsWith("http://", ignoreCase = true)
        ) {
            return null
        }

        val lower = endpointUrl.lowercase(Locale.US)
        val requestUrl = if (lower.contains("mapserver") || lower.contains("featureserver")) {
            val base = endpointUrl.trimEnd('/')
            val identifyBase = if (base.lowercase(Locale.US).endsWith("/identify")) base else "$base/identify"
            val extent = String.format(
                Locale.US,
                "%.6f,%.6f,%.6f,%.6f",
                lng - 0.01,
                lat - 0.01,
                lng + 0.01,
                lat + 0.01,
            )
            val geom = URLEncoder.encode(String.format(Locale.US, "{\"x\":%.6f,\"y\":%.6f}", lng, lat), "UTF-8")
            "$identifyBase?geometry=$geom&geometryType=esriGeometryPoint&sr=4326" +
                "&layers=all&tolerance=6&mapExtent=$extent&imageDisplay=600,600,96&returnGeometry=false&f=json"
        } else {
            // Treat as OGC WMS base URL (if user already included LAYERS, preserve query params)
            val delta = 0.001
            val bbox = String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", lng - delta, lat - delta, lng + delta, lat + delta)
            val sep = if (endpointUrl.contains("?")) "&" else "?"
            "${endpointUrl}${sep}SERVICE=WMS&VERSION=1.1.1&REQUEST=GetFeatureInfo" +
                "&SRS=EPSG:4326&BBOX=$bbox&WIDTH=101&HEIGHT=101&X=50&Y=50&INFO_FORMAT=application/json&FEATURE_COUNT=5"
        }

        val body = executeGet(requestUrl) ?: return null
        return parseWmsOrGeoJsonBody(body, sourceName = "Custom State GIS")
    }

    private fun parseWmsOrGeoJsonBody(rawText: String, sourceName: String): SurveyLookupResult? {
        val trimmed = rawText.trimStart()
        if (trimmed.isEmpty()) return null

        // 1. JSON (GeoJSON FeatureCollection or ArcGIS Identify results)
        if (trimmed.startsWith("{")) {
            return runCatching {
                val root = JSONObject(trimmed)
                val features = root.optJSONArray("features")
                if (features != null) {
                    for (i in 0 until features.length()) {
                        val obj = features.optJSONObject(i) ?: continue
                        val props = obj.optJSONObject("properties") ?: obj.optJSONObject("attributes") ?: continue
                        val survey = extractBestValue(props, primarySurveyKeys)
                            ?: extractBestValue(props, plotFallbackKeys)
                        if (survey != null) {
                            return SurveyLookupResult(
                                surveyNumber = survey,
                                surveyKind = "SURVEY NO",
                                source = sourceName,
                                villageOrWard = extractBestValue(props, villageAttributeKeys).orEmpty(),
                                talukOrSubDistrict = extractBestValue(props, talukAttributeKeys).orEmpty(),
                                district = extractBestValue(props, districtAttributeKeys).orEmpty(),
                            )
                        }
                    }
                }
                val arcResults = root.optJSONArray("results")
                if (arcResults != null) {
                    for (i in 0 until arcResults.length()) {
                        val attrs = arcResults.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                        val survey = extractBestValue(attrs, primarySurveyKeys)
                            ?: extractBestValue(attrs, plotFallbackKeys)
                        if (survey != null) {
                            return SurveyLookupResult(
                                surveyNumber = survey,
                                surveyKind = "SURVEY NO",
                                source = sourceName,
                                villageOrWard = extractBestValue(attrs, villageAttributeKeys).orEmpty(),
                                talukOrSubDistrict = extractBestValue(attrs, talukAttributeKeys).orEmpty(),
                                district = extractBestValue(attrs, districtAttributeKeys).orEmpty(),
                            )
                        }
                    }
                }
                null
            }.getOrNull()
        }

        // 2. Plain text / GML / HTML key=value parsing (common on Indian GeoServer WMS layers)
        val kvRegex = Regex(
            pattern = "(?i)\\b(survey_?no|sy_?no|survey_?num(?:ber)?|khasra_?no|khasra|gat_?no|gut_?no|plot_?no|parcel_?id|ulpin)\\s*[:=>]\\s*['\"]?([A-Za-z0-9/\\-]{1,24})['\"]?",
        )
        val match = kvRegex.find(rawText) ?: return null
        val value = match.groupValues.getOrNull(2)?.trim().orEmpty()
        if (value.isEmpty() || value.equals("null", ignoreCase = true) || value == "0" || value == "-") {
            return null
        }
        return SurveyLookupResult(
            surveyNumber = value,
            surveyKind = "SURVEY NO",
            source = sourceName,
        )
    }

    private fun extractBestValue(obj: JSONObject, candidateKeys: List<String>): String? {
        val keyMap = HashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            keyMap[k.lowercase(Locale.US)] = k
        }
        for (candidate in candidateKeys) {
            val actualKey = keyMap[candidate] ?: continue
            val raw = obj.opt(actualKey)?.toString()?.trim().orEmpty()
            if (raw.isNotEmpty() && !raw.equals("null", ignoreCase = true) && raw != "0" && raw != "-") {
                return raw
            }
        }
        return null
    }

    private fun firstNonBlank(vararg values: String?): String {
        for (v in values) {
            val trimmed = v?.trim().orEmpty()
            if (trimmed.isNotEmpty() && !trimmed.equals("null", ignoreCase = true)) {
                return trimmed
            }
        }
        return ""
    }

    private fun executeGet(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "GPSGeoshot/1.0 (Android; Multi-Source Cadastral Lookup)")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }
}
