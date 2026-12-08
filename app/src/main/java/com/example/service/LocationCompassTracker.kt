package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.SurveyLookupStatus
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

class LocationCompassTracker(private val context: Context) : SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val surveyLookupService = SurveyNumberLookupService()

    private val _telemetry = MutableStateFlow(GpsTelemetry())
    val telemetry: StateFlow<GpsTelemetry> = _telemetry.asStateFlow()

    private var isLocationTracking = false
    private var isCompassTracking = false
    private var autoSurveyEnabled = true
    private var searchRadiusMeters: Int = 100
    private var includePlotRefFallback: Boolean = true
    private var customGisEndpoint: String = ""

    private var lastGeocodedLat: Double? = null
    private var lastGeocodedLng: Double? = null
    private var lastGeocodeTimeMs: Long = 0L
    private var lastGeocodeSucceeded: Boolean = false

    private var lastSurveyLookupLat: Double? = null
    private var lastSurveyLookupLng: Double? = null
    private var lastSurveyLookupTimeMs: Long = 0L
    private var lastSurveyLookupResolved: Boolean = false
    private var activeSurveyJob: Job? = null
    private var clockTickerJob: Job? = null

    private val distanceBuffer = FloatArray(1)
    private val geocoder: Geocoder? by lazy {
        if (Geocoder.isPresent()) Geocoder(context, Locale.getDefault()) else null
    }
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val gravityValues = FloatArray(3)
    private val magneticValues = FloatArray(3)
    private var hasGravity = false
    private var hasMagnetic = false
    private var smoothedAzimuth: Float? = null
    private var lastEmittedAzimuth: Float? = null
    private var lastCompassEmitMs: Long = 0L

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            handleNewLocation(location)
        }
    }

    fun startClockTicker() {
        if (clockTickerJob?.isActive == true) return
        _telemetry.update { it.copy(timestampMillis = System.currentTimeMillis()) }
        clockTickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                _telemetry.update { it.copy(timestampMillis = System.currentTimeMillis()) }
            }
        }
    }

    fun stopClockTicker() {
        clockTickerJob?.cancel()
        clockTickerJob = null
    }

    fun release() {
        stopClockTicker()
        stopLocationUpdates()
        stopCompass()
        activeSurveyJob?.cancel()
        scope.cancel()
    }

    fun updateLookupConfig(
        autoEnabled: Boolean,
        radiusMeters: Int,
        includePlotFallback: Boolean,
        customEndpoint: String,
    ) {
        val paramsChanged = autoSurveyEnabled != autoEnabled ||
            searchRadiusMeters != radiusMeters ||
            includePlotRefFallback != includePlotFallback ||
            customGisEndpoint != customEndpoint.trim()

        autoSurveyEnabled = autoEnabled
        searchRadiusMeters = radiusMeters
        includePlotRefFallback = includePlotFallback
        customGisEndpoint = customEndpoint.trim()

        if (!autoEnabled) {
            activeSurveyJob?.cancel()
            _telemetry.update {
                it.copy(surveyLookupStatus = SurveyLookupStatus.IDLE)
            }
        } else if (paramsChanged) {
            val current = _telemetry.value
            val lat = current.latitude
            val lng = current.longitude
            if (lat != null && lng != null) {
                maybeLookupSurveyAndLocation(lat, lng, force = true)
            }
        }
    }

    fun forceRefreshSurveyNumber() {
        val current = _telemetry.value
        val lat = current.latitude
        val lng = current.longitude
        if (lat != null && lng != null) {
            maybeReverseGeocode(lat, lng, force = true)
            maybeLookupSurveyAndLocation(lat, lng, force = true)
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        if (isLocationTracking) return
        isLocationTracking = true

        fusedClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                handleNewLocation(location)
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(800L)
            .setMaxUpdateDelayMillis(3000L)
            .build()

        runCatching {
            fusedClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper(),
            )
        }.onFailure {
            isLocationTracking = false
        }
    }

    @SuppressLint("MissingPermission")
    fun requestImmediateFix() {
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location ->
                if (location != null) {
                    handleNewLocation(location, forceSurveyLookup = true)
                }
            }
    }

    fun stopLocationUpdates() {
        if (!isLocationTracking) return
        isLocationTracking = false
        activeSurveyJob?.cancel()
        activeSurveyJob = null
        runCatching { fusedClient.removeLocationUpdates(locationCallback) }
    }

    fun startCompass() {
        if (isCompassTracking) return
        val manager = sensorManager ?: return
        val rotationSensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotationSensor != null) {
            manager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_NORMAL)
            isCompassTracking = true
            _telemetry.update { it.copy(hasCompassSensor = true) }
        } else {
            val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val magnet = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (accel != null && magnet != null) {
                manager.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL)
                manager.registerListener(this, magnet, SensorManager.SENSOR_DELAY_NORMAL)
                isCompassTracking = true
                _telemetry.update { it.copy(hasCompassSensor = true) }
            }
        }
    }

    fun stopCompass() {
        if (!isCompassTracking) return
        isCompassTracking = false
        sensorManager?.unregisterListener(this)
    }

    private fun handleNewLocation(location: Location, forceSurveyLookup: Boolean = false) {
        val alt = if (location.hasAltitude()) location.altitude else null
        val acc = if (location.hasAccuracy()) location.accuracy else null
        val plusCode = GeoFormatters.encodePlusCode(location.latitude, location.longitude)

        _telemetry.update { current ->
            current.copy(
                latitude = location.latitude,
                longitude = location.longitude,
                altitudeMeters = alt ?: current.altitudeMeters,
                accuracyMeters = acc,
                plusCode = plusCode,
                timestampMillis = System.currentTimeMillis(),
            )
        }
        maybeReverseGeocode(location.latitude, location.longitude, force = forceSurveyLookup)
        maybeLookupSurveyAndLocation(location.latitude, location.longitude, force = forceSurveyLookup)
    }

    private fun maybeLookupSurveyAndLocation(lat: Double, lng: Double, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prevLat = lastSurveyLookupLat
        val prevLng = lastSurveyLookupLng
        val movedEnough = if (prevLat == null || prevLng == null) {
            true
        } else {
            Location.distanceBetween(prevLat, prevLng, lat, lng, distanceBuffer)
            distanceBuffer[0] >= 15f
        }
        val stationaryCooldownMs = if (lastSurveyLookupResolved) 300_000L else 30_000L
        if (!force && !movedEnough && (now - lastSurveyLookupTimeMs) < stationaryCooldownMs) return

        lastSurveyLookupLat = lat
        lastSurveyLookupLng = lng
        lastSurveyLookupTimeMs = now

        val snapshot = _telemetry.value
        val shouldLookUpSurvey = autoSurveyEnabled

        activeSurveyJob?.cancel()
        if (shouldLookUpSurvey) {
            _telemetry.update { it.copy(surveyLookupStatus = SurveyLookupStatus.LOOKING_UP) }
        }

        activeSurveyJob = scope.launch {
            val result = surveyLookupService.lookupSurveyDetails(
                SurveyLookupParams(
                    latitude = lat,
                    longitude = lng,
                    stateHint = snapshot.state,
                    districtHint = snapshot.district,
                    talukHint = snapshot.talukOrSubDistrict,
                    villageHint = snapshot.villageOrWard,
                    postalCodeHint = snapshot.postalCode,
                    searchRadiusMeters = searchRadiusMeters,
                    includePlotRefFallback = includePlotRefFallback,
                    customGisEndpoint = customGisEndpoint,
                ),
            )

            lastSurveyLookupResolved = result.hasSurveyNumber || result.hasAnyLocationDetail

            _telemetry.update { current ->
                val resolvedStreet = current.addressLine.ifBlank { result.streetAddress }
                val resolvedVillage = result.villageOrWard.ifBlank { current.villageOrWard }
                val resolvedTaluk = result.talukOrSubDistrict.ifBlank { current.talukOrSubDistrict }
                val resolvedDistrict = result.district.ifBlank { current.district }
                val resolvedState = result.state.ifBlank { current.state }
                val resolvedPin = result.postalCode.ifBlank { current.postalCode }
                val resolvedCountry = result.countryName.ifBlank { current.countryName }

                val builtLocality = listOf(
                    resolvedDistrict.ifBlank { resolvedTaluk },
                    resolvedState,
                    resolvedPin,
                ).filter { it.isNotBlank() }
                    .distinctBy { it.lowercase(Locale.US) }
                    .joinToString(", ")

                val resolvedLocality = current.localityLine.ifBlank { builtLocality }

                val methodsSummary = if (result.checkedMethodNames.isNotEmpty()) {
                    "Checked ${result.methodsChecked} sources: ${result.checkedMethodNames.joinToString(", ")}"
                } else {
                    ""
                }

                current.copy(
                    addressLine = resolvedStreet,
                    localityLine = resolvedLocality,
                    villageOrWard = resolvedVillage,
                    talukOrSubDistrict = resolvedTaluk,
                    district = resolvedDistrict,
                    state = resolvedState,
                    postalCode = resolvedPin,
                    countryName = resolvedCountry,
                    autoSurveyNumber = if (shouldLookUpSurvey) result.surveyNumber else current.autoSurveyNumber,
                    autoSurveyKind = if (shouldLookUpSurvey) result.surveyKind else current.autoSurveyKind,
                    autoSurveySource = if (shouldLookUpSurvey) result.source else current.autoSurveySource,
                    surveyMethodsSummary = methodsSummary,
                    surveyLookupStatus = when {
                        !shouldLookUpSurvey -> SurveyLookupStatus.IDLE
                        result.hasSurveyNumber -> SurveyLookupStatus.FOUND
                        else -> SurveyLookupStatus.NOT_AVAILABLE
                    },
                )
            }
        }
    }

    suspend fun lookupSurveyOnce(
        lat: Double,
        lng: Double,
        config: StampConfig,
    ): SurveyLookupResult {
        return surveyLookupService.lookupSurveyDetails(
            SurveyLookupParams(
                latitude = lat,
                longitude = lng,
                searchRadiusMeters = config.surveySearchRadius.meters,
                includePlotRefFallback = config.includePlotRefFallback,
                customGisEndpoint = config.customGisEndpoint,
            ),
        )
    }

    private fun maybeReverseGeocode(lat: Double, lng: Double, force: Boolean = false) {
        val activeGeocoder = geocoder ?: return
        val now = System.currentTimeMillis()
        val prevLat = lastGeocodedLat
        val prevLng = lastGeocodedLng
        val movedEnough = if (prevLat == null || prevLng == null) {
            true
        } else {
            Location.distanceBetween(prevLat, prevLng, lat, lng, distanceBuffer)
            distanceBuffer[0] >= 25f
        }
        val stationaryCooldownMs = if (lastGeocodeSucceeded) 300_000L else 25_000L
        if (!force && !movedEnough && (now - lastGeocodeTimeMs) < stationaryCooldownMs) return

        lastGeocodedLat = lat
        lastGeocodedLng = lng
        lastGeocodeTimeMs = now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                activeGeocoder.getFromLocation(lat, lng, 1) { addresses ->
                    applyAddress(addresses.firstOrNull())
                }
            }
        } else {
            scope.launch(Dispatchers.IO) {
                val address = runCatching {
                    @Suppress("DEPRECATION")
                    activeGeocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    applyAddress(address)
                }
            }
        }
    }

    private fun applyAddress(address: Address?) {
        if (address == null) return
        lastGeocodeSucceeded = true
        val street = listOfNotNull(
            address.subThoroughfare,
            address.thoroughfare,
        ).joinToString(" ").ifBlank {
            address.featureName?.takeIf { !it.equals(address.locality, ignoreCase = true) }.orEmpty()
        }
        val locality = listOfNotNull(
            address.locality ?: address.subAdminArea,
            address.adminArea,
            address.postalCode,
        ).distinct().joinToString(", ")

        val primaryLine = street.ifBlank {
            address.getAddressLine(0)?.substringBefore(",")?.trim().orEmpty()
        }

        _telemetry.update { current ->
            current.copy(
                addressLine = primaryLine.ifBlank { current.addressLine },
                localityLine = locality.ifBlank { current.localityLine },
                villageOrWard = address.subLocality?.trim().orEmpty().ifBlank { current.villageOrWard },
                talukOrSubDistrict = address.locality?.trim().orEmpty().ifBlank { current.talukOrSubDistrict },
                district = address.subAdminArea?.trim().orEmpty().ifBlank { current.district },
                state = address.adminArea?.trim().orEmpty().ifBlank { current.state },
                postalCode = address.postalCode?.trim().orEmpty().ifBlank { current.postalCode },
                countryName = address.countryName?.trim().orEmpty().ifBlank { current.countryName },
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawAzimuthDeg: Float? = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, gravityValues, 0, 3)
                hasGravity = true
                computeFallbackAzimuth()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magneticValues, 0, 3)
                hasMagnetic = true
                computeFallbackAzimuth()
            }
            else -> null
        }

        if (rawAzimuthDeg != null) {
            val normalized = ((rawAzimuthDeg % 360f) + 360f) % 360f
            val prev = smoothedAzimuth
            val next = if (prev == null) {
                normalized
            } else {
                var diff = normalized - prev
                if (diff > 180f) diff -= 360f
                if (diff < -180f) diff += 360f
                if (abs(diff) < 1.0f) prev else ((prev + diff * 0.22f) + 360f) % 360f
            }
            smoothedAzimuth = next

            val now = System.currentTimeMillis()
            val lastEmitted = lastEmittedAzimuth
            val deltaFromEmitted = if (lastEmitted == null) {
                360f
            } else {
                var d = next - lastEmitted
                if (d > 180f) d -= 360f
                if (d < -180f) d += 360f
                abs(d)
            }
            if (lastEmitted == null || (deltaFromEmitted >= 1.5f && (now - lastCompassEmitMs) >= 150L)) {
                lastEmittedAzimuth = next
                lastCompassEmitMs = now
                _telemetry.update { it.copy(headingDegrees = next, hasCompassSensor = true) }
            }
        }
    }

    private fun computeFallbackAzimuth(): Float? {
        if (!hasGravity || !hasMagnetic) return null
        val ok = SensorManager.getRotationMatrix(rotationMatrix, null, gravityValues, magneticValues)
        if (!ok) return null
        SensorManager.getOrientation(rotationMatrix, orientationAngles)
        return Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    suspend fun reverseGeocodeOnce(lat: Double, lng: Double): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val activeGeocoder = geocoder ?: return@withContext "" to ""
            runCatching {
                @Suppress("DEPRECATION")
                val address = activeGeocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                if (address == null) {
                    "" to ""
                } else {
                    val street = listOfNotNull(
                        address.subThoroughfare,
                        address.thoroughfare,
                    ).joinToString(" ").ifBlank {
                        address.getAddressLine(0)?.substringBefore(",")?.trim().orEmpty()
                    }
                    val locality = listOfNotNull(
                        address.locality ?: address.subAdminArea,
                        address.adminArea,
                        address.postalCode,
                    ).distinct().joinToString(", ")
                    street to locality
                }
            }.getOrDefault("" to "")
        }
}
