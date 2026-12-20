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
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure JVM representation of a location sample used to arbitrate fix quality across
 * FusedLocationProvider, LocationManager, and cached fixes without Android framework dependencies.
 */
data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val timeMillis: Long,
    val provider: String?,
)

object LocationQualityFilter {
    private const val SIGNIFICANT_TIME_DELTA_MS = 20_000L
    private const val MAX_STALE_LAST_KNOWN_AGE_MS = 30 * 60 * 1000L
    private const val STEADY_STATE_ACCURACY_METERS = 25f
    private const val STEADY_STATE_MAX_AGE_MS = 15_000L

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean {
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
        // Reject uninitialized null-island (0, 0) fixes
        if (abs(latitude) < 1e-6 && abs(longitude) < 1e-6) return false
        return true
    }

    fun isUsableLastKnown(sample: LocationSample, nowMillis: Long): Boolean {
        if (!isValidCoordinate(sample.latitude, sample.longitude)) return false
        val ageMs = nowMillis - sample.timeMillis
        return ageMs <= MAX_STALE_LAST_KNOWN_AGE_MS
    }

    /**
     * Returns true when [candidate] should replace [current].
     * Always accepts the very first valid fix so GPS info appears immediately, while protecting
     * a fresh accurate GNSS lock from being overwritten by an older or noisy coarse network jump.
     */
    fun isBetterLocation(candidate: LocationSample, current: LocationSample?): Boolean {
        if (!isValidCoordinate(candidate.latitude, candidate.longitude)) return false
        if (current == null) return true

        val timeDeltaMs = candidate.timeMillis - current.timeMillis
        val isSignificantlyNewer = timeDeltaMs > SIGNIFICANT_TIME_DELTA_MS
        val isSignificantlyOlder = timeDeltaMs < -SIGNIFICANT_TIME_DELTA_MS
        val isNewer = timeDeltaMs >= 0L

        if (isSignificantlyNewer) return true
        if (isSignificantlyOlder) return false

        val candidateAcc = candidate.accuracyMeters?.takeIf { it.isFinite() && it > 0f } ?: Float.MAX_VALUE
        val currentAcc = current.accuracyMeters?.takeIf { it.isFinite() && it > 0f } ?: Float.MAX_VALUE
        val accDelta = candidateAcc - currentAcc

        val isMoreAccurate = accDelta < 0f
        val isMuchLessAccurate = accDelta > 40f && candidateAcc > 50f
        val isSameProvider = candidate.provider != null && candidate.provider == current.provider

        return when {
            isMoreAccurate -> true
            isNewer && !isMuchLessAccurate -> true
            isNewer && isSameProvider && candidateAcc <= currentAcc * 2f -> true
            else -> false
        }
    }

    fun isAccurateEnoughForSteadyState(sample: LocationSample, nowMillis: Long): Boolean {
        val acc = sample.accuracyMeters ?: return false
        val ageMs = (nowMillis - sample.timeMillis).coerceAtLeast(0L)
        return acc.isFinite() && acc in 0.1f..STEADY_STATE_ACCURACY_METERS && ageMs <= STEADY_STATE_MAX_AGE_MS
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return r * c
    }
}

private data class CachedGeocodeRecord(
    val latitude: Double,
    val longitude: Double,
    val savedAtMillis: Long,
    val addressLine: String,
    val localityLine: String,
    val villageOrWard: String,
    val talukOrSubDistrict: String,
    val district: String,
    val state: String,
    val postalCode: String,
    val countryName: String,
)

class LocationCompassTracker(private val context: Context) : SensorEventListener {

    companion object {
        private const val GEOCODE_PREFS = "geoshot_geocode_cache"
        private const val CACHE_RADIUS_METERS = 35.0
        private const val CACHE_FRESH_DURATION_MS = 10 * 60 * 1000L
        private const val GEOCODE_SUCCESS_COOLDOWN_MS = 300_000L
        private const val GEOCODE_RETRY_COOLDOWN_MS = 4_000L
        private const val GEOCODE_TIMEOUT_MS = 4_500L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val _telemetry = MutableStateFlow(GpsTelemetry())
    val telemetry: StateFlow<GpsTelemetry> = _telemetry.asStateFlow()

    private var isLocationTracking = false
    private var isInFastAcquisitionMode = false
    private var isFallbackListenerActive = false
    private var isCompassTracking = false

    private var bestSample: LocationSample? = null
    private var balancedFixTokenSource: CancellationTokenSource? = null
    private var highAccuracyFixTokenSource: CancellationTokenSource? = null
    private var bootstrapLastKnownJob: Job? = null

    @Volatile
    private var cachedGeocode: CachedGeocodeRecord? = null
    private var hasLoadedGeocodeCache = false

    @Volatile
    private var lastGeocodedLat: Double? = null
    @Volatile
    private var lastGeocodedLng: Double? = null
    @Volatile
    private var lastGeocodeTimeMs: Long = 0L
    @Volatile
    private var lastGeocodeSucceeded: Boolean = false

    private var clockTickerJob: Job? = null
    private var geocodeJob: Job? = null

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

    private val fallbackLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleNewLocation(location)
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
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
        scope.cancel()
    }

    /**
     * Pre-warms cached geocode records and triggers a fast initial location seed without
     * waiting for the camera UI lifecycle to finish mounting.
     */
    @SuppressLint("MissingPermission")
    fun warmUpLocation() {
        ensureGeocodeCacheLoadedAsync()
        if (!isLocationTracking) {
            startLocationUpdates()
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        ensureGeocodeCacheLoadedAsync()
        if (isLocationTracking) return
        isLocationTracking = true

        // Stage 0: Instant OS last-known fix from Fused + LocationManager providers
        seedFromLastKnownLocations()

        // Stage 1: Zero-batching fast acquisition FLP updates
        val alreadyAccurate = bestSample?.let {
            LocationQualityFilter.isAccurateEnoughForSteadyState(it, System.currentTimeMillis())
        } == true

        registerFusedLocationUpdates(fastMode = !alreadyAccurate)

        // Stage 2: Parallel Balanced (sub-second Wi-Fi/Cell) + High-Accuracy (GNSS) current fix
        if (!alreadyAccurate) {
            requestParallelImmediateFixes(forceGeocode = false)
            startFallbackLocationManagerListeners()
        }
    }

    @SuppressLint("MissingPermission")
    fun requestImmediateFix() {
        ensureGeocodeCacheLoadedAsync()
        seedFromLastKnownLocations()
        if (isLocationTracking && !isInFastAcquisitionMode) {
            registerFusedLocationUpdates(fastMode = true)
        }
        startFallbackLocationManagerListeners()
        requestParallelImmediateFixes(forceGeocode = true)
    }

    fun stopLocationUpdates() {
        bootstrapLastKnownJob?.cancel()
        bootstrapLastKnownJob = null
        cancelImmediateFixTokens()
        stopFallbackLocationManagerListeners()
        geocodeJob?.cancel()
        geocodeJob = null
        if (!lastGeocodeSucceeded) {
            // Ensure an interrupted geocode retries immediately when tracking resumes
            lastGeocodeTimeMs = 0L
        }
        if (!isLocationTracking) return
        isLocationTracking = false
        isInFastAcquisitionMode = false
        runCatching { fusedClient.removeLocationUpdates(locationCallback) }
    }

    @SuppressLint("MissingPermission")
    private fun seedFromLastKnownLocations() {
        val now = System.currentTimeMillis()
        runCatching {
            fusedClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    val sample = location.toSample()
                    if (LocationQualityFilter.isUsableLastKnown(sample, System.currentTimeMillis())) {
                        handleNewLocation(location)
                    }
                }
            }
        }

        val lm = locationManager ?: return
        bootstrapLastKnownJob?.cancel()
        bootstrapLastKnownJob = scope.launch(Dispatchers.IO) {
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                add(LocationManager.GPS_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }
            var freshest: Location? = null
            var freshestSample: LocationSample? = null
            for (provider in providers) {
                val candidate = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
                val candidateSample = candidate.toSample()
                if (!LocationQualityFilter.isUsableLastKnown(candidateSample, now)) continue
                if (LocationQualityFilter.isBetterLocation(candidateSample, freshestSample)) {
                    freshest = candidate
                    freshestSample = candidateSample
                }
            }
            if (freshest != null) {
                withContext(Dispatchers.Main.immediate) {
                    handleNewLocation(freshest)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerFusedLocationUpdates(fastMode: Boolean) {
        val request = if (fastMode) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .setMaxUpdateDelayMillis(0L)
                .setWaitForAccurateLocation(false)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500L)
                .setMinUpdateIntervalMillis(1200L)
                .setMaxUpdateDelayMillis(0L)
                .setWaitForAccurateLocation(false)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .build()
        }

        isInFastAcquisitionMode = fastMode
        runCatching {
            fusedClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper(),
            )
        }.onFailure {
            if (fastMode) {
                isInFastAcquisitionMode = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestParallelImmediateFixes(forceGeocode: Boolean) {
        cancelImmediateFixTokens()

        // 1. Sub-second indoor/urban fix via Wi-Fi + Cell + Fused (arrives in ~200-800ms)
        val balancedToken = CancellationTokenSource().also { balancedFixTokenSource = it }
        val balancedRequest = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setMaxUpdateAgeMillis(120_000L)
            .setDurationMillis(4_000L)
            .build()
        runCatching {
            fusedClient.getCurrentLocation(balancedRequest, balancedToken.token)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        handleNewLocation(location, forceGeocode = forceGeocode)
                    }
                }
        }

        // 2. High-accuracy GNSS fix in parallel to refine precision & altitude
        val highAccToken = CancellationTokenSource().also { highAccuracyFixTokenSource = it }
        val highAccRequest = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setMaxUpdateAgeMillis(10_000L)
            .setDurationMillis(10_000L)
            .build()
        runCatching {
            fusedClient.getCurrentLocation(highAccRequest, highAccToken.token)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        handleNewLocation(location, forceGeocode = forceGeocode)
                    }
                }
        }
    }

    private fun cancelImmediateFixTokens() {
        balancedFixTokenSource?.cancel()
        balancedFixTokenSource = null
        highAccuracyFixTokenSource?.cancel()
        highAccuracyFixTokenSource = null
    }

    @SuppressLint("MissingPermission")
    private fun startFallbackLocationManagerListeners() {
        if (isFallbackListenerActive) return
        val lm = locationManager ?: return
        var attachedAny = false
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        for (provider in providers) {
            val enabled = runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)
            if (enabled) {
                val ok = runCatching {
                    lm.requestLocationUpdates(
                        provider,
                        1000L,
                        0f,
                        fallbackLocationListener,
                        Looper.getMainLooper(),
                    )
                }.isSuccess
                if (ok) attachedAny = true
            }
        }
        isFallbackListenerActive = attachedAny
    }

    private fun stopFallbackLocationManagerListeners() {
        if (!isFallbackListenerActive) return
        isFallbackListenerActive = false
        runCatching { locationManager?.removeUpdates(fallbackLocationListener) }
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

    private fun Location.toSample(): LocationSample = LocationSample(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        timeMillis = time.takeIf { it > 0L } ?: System.currentTimeMillis(),
        provider = provider,
    )

    private fun handleNewLocation(location: Location, forceGeocode: Boolean = false) {
        val candidateSample = location.toSample()
        if (!LocationQualityFilter.isBetterLocation(candidateSample, bestSample)) {
            if (forceGeocode) {
                maybeReverseGeocode(location.latitude, location.longitude, force = true)
            }
            return
        }
        bestSample = candidateSample

        // Step down from fast acquisition mode once a fresh accurate GNSS fix is locked
        val now = System.currentTimeMillis()
        if (LocationQualityFilter.isAccurateEnoughForSteadyState(candidateSample, now)) {
            stopFallbackLocationManagerListeners()
            if (isLocationTracking && isInFastAcquisitionMode) {
                registerFusedLocationUpdates(fastMode = false)
            }
        }

        val alt = if (location.hasAltitude()) location.altitude else null
        val acc = if (location.hasAccuracy()) location.accuracy else null
        val current = _telemetry.value

        val samePosition = current.latitude != null &&
            current.longitude != null &&
            abs(location.latitude - current.latitude) < 1e-6 &&
            abs(location.longitude - current.longitude) < 1e-6 &&
            (alt == null || current.altitudeMeters == null || abs(alt - current.altitudeMeters) < 0.5) &&
            (acc == null || current.accuracyMeters == null || abs(acc - current.accuracyMeters) < 0.5f)

        if (!samePosition || current.plusCode.isBlank()) {
            val plusCode = GeoFormatters.encodePlusCode(location.latitude, location.longitude)
            _telemetry.update { state ->
                state.copy(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    altitudeMeters = alt ?: state.altitudeMeters,
                    accuracyMeters = acc,
                    plusCode = plusCode,
                    timestampMillis = now,
                )
            }
        }

        // Hydrate street/city instantly from local geocode cache if within 35m
        val hydratedFreshFromCache = tryHydrateFromGeocodeCache(location.latitude, location.longitude, now)
        maybeReverseGeocode(
            lat = location.latitude,
            lng = location.longitude,
            force = forceGeocode,
            skipIfCacheFresh = hydratedFreshFromCache,
        )
    }

    private fun ensureGeocodeCacheLoadedAsync() {
        if (hasLoadedGeocodeCache) return
        hasLoadedGeocodeCache = true
        scope.launch(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(GEOCODE_PREFS, Context.MODE_PRIVATE)
            val savedAt = prefs.getLong("saved_at", 0L)
            if (savedAt <= 0L) return@launch
            val latBits = prefs.getLong("lat_bits", Long.MIN_VALUE)
            val lngBits = prefs.getLong("lng_bits", Long.MIN_VALUE)
            if (latBits == Long.MIN_VALUE || lngBits == Long.MIN_VALUE) return@launch
            val record = CachedGeocodeRecord(
                latitude = Double.fromBits(latBits),
                longitude = Double.fromBits(lngBits),
                savedAtMillis = savedAt,
                addressLine = prefs.getString("address_line", "").orEmpty(),
                localityLine = prefs.getString("locality_line", "").orEmpty(),
                villageOrWard = prefs.getString("village_or_ward", "").orEmpty(),
                talukOrSubDistrict = prefs.getString("taluk_or_sub_district", "").orEmpty(),
                district = prefs.getString("district", "").orEmpty(),
                state = prefs.getString("state", "").orEmpty(),
                postalCode = prefs.getString("postal_code", "").orEmpty(),
                countryName = prefs.getString("country_name", "").orEmpty(),
            )
            if (record.addressLine.isNotBlank() || record.localityLine.isNotBlank()) {
                cachedGeocode = record
                val current = _telemetry.value
                val lat = current.latitude
                val lng = current.longitude
                if (lat != null && lng != null && current.addressLine.isBlank() && current.localityLine.isBlank()) {
                    tryHydrateFromGeocodeCache(lat, lng, System.currentTimeMillis())
                }
            }
        }
    }

    private fun tryHydrateFromGeocodeCache(lat: Double, lng: Double, now: Long): Boolean {
        val record = cachedGeocode ?: return false
        val dist = LocationQualityFilter.distanceMeters(record.latitude, record.longitude, lat, lng)
        if (dist > CACHE_RADIUS_METERS) return false

        val current = _telemetry.value
        if (current.addressLine.isBlank() && current.localityLine.isBlank()) {
            _telemetry.update { state ->
                state.copy(
                    addressLine = record.addressLine.ifBlank { state.addressLine },
                    localityLine = record.localityLine.ifBlank { state.localityLine },
                    villageOrWard = record.villageOrWard.ifBlank { state.villageOrWard },
                    talukOrSubDistrict = record.talukOrSubDistrict.ifBlank { state.talukOrSubDistrict },
                    district = record.district.ifBlank { state.district },
                    state = record.state.ifBlank { state.state },
                    postalCode = record.postalCode.ifBlank { state.postalCode },
                    countryName = record.countryName.ifBlank { state.countryName },
                )
            }
        }
        val isFresh = (now - record.savedAtMillis) <= CACHE_FRESH_DURATION_MS
        if (isFresh) {
            lastGeocodedLat = lat
            lastGeocodedLng = lng
            lastGeocodeTimeMs = now
            lastGeocodeSucceeded = true
        }
        return isFresh
    }

    private fun persistGeocodeCache(lat: Double, lng: Double, telemetry: GpsTelemetry) {
        if (telemetry.addressLine.isBlank() && telemetry.localityLine.isBlank()) return
        val now = System.currentTimeMillis()
        val record = CachedGeocodeRecord(
            latitude = lat,
            longitude = lng,
            savedAtMillis = now,
            addressLine = telemetry.addressLine,
            localityLine = telemetry.localityLine,
            villageOrWard = telemetry.villageOrWard,
            talukOrSubDistrict = telemetry.talukOrSubDistrict,
            district = telemetry.district,
            state = telemetry.state,
            postalCode = telemetry.postalCode,
            countryName = telemetry.countryName,
        )
        cachedGeocode = record
        scope.launch(Dispatchers.IO) {
            context.getSharedPreferences(GEOCODE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong("lat_bits", lat.toRawBits())
                .putLong("lng_bits", lng.toRawBits())
                .putLong("saved_at", now)
                .putString("address_line", record.addressLine)
                .putString("locality_line", record.localityLine)
                .putString("village_or_ward", record.villageOrWard)
                .putString("taluk_or_sub_district", record.talukOrSubDistrict)
                .putString("district", record.district)
                .putString("state", record.state)
                .putString("postal_code", record.postalCode)
                .putString("country_name", record.countryName)
                .apply()
        }
    }

    private fun maybeReverseGeocode(
        lat: Double,
        lng: Double,
        force: Boolean = false,
        skipIfCacheFresh: Boolean = false,
    ) {
        if (skipIfCacheFresh && !force) return
        val activeGeocoder = geocoder ?: return
        val now = System.currentTimeMillis()
        val prevLat = lastGeocodedLat
        val prevLng = lastGeocodedLng
        val movedEnough = if (prevLat == null || prevLng == null) {
            true
        } else {
            LocationQualityFilter.distanceMeters(prevLat, prevLng, lat, lng) >= 25.0
        }
        val stationaryCooldownMs = if (lastGeocodeSucceeded) {
            GEOCODE_SUCCESS_COOLDOWN_MS
        } else {
            GEOCODE_RETRY_COOLDOWN_MS
        }
        if (!force && !movedEnough && (now - lastGeocodeTimeMs) < stationaryCooldownMs) return

        lastGeocodedLat = lat
        lastGeocodedLng = lng
        lastGeocodeTimeMs = now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                activeGeocoder.getFromLocation(
                    lat,
                    lng,
                    1,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            val first = addresses.firstOrNull()
                            if (first != null) {
                                applyAddress(first, lat, lng)
                            } else {
                                lastGeocodeSucceeded = false
                            }
                        }

                        override fun onError(errorMessage: String?) {
                            lastGeocodeSucceeded = false
                            // Allow fast retry on the next GPS update
                            lastGeocodeTimeMs = System.currentTimeMillis() - (GEOCODE_RETRY_COOLDOWN_MS / 2L)
                        }
                    },
                )
            }.onFailure {
                lastGeocodeSucceeded = false
                lastGeocodeTimeMs = 0L
            }
        } else {
            geocodeJob?.cancel()
            geocodeJob = scope.launch(Dispatchers.IO) {
                val address = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        activeGeocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                    }.getOrNull()
                }
                withContext(Dispatchers.Main) {
                    if (address != null) {
                        applyAddress(address, lat, lng)
                    } else {
                        lastGeocodeSucceeded = false
                    }
                }
            }
        }
    }

    private fun applyAddress(address: Address?, lat: Double, lng: Double) {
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

        var updatedSnapshot: GpsTelemetry? = null
        _telemetry.update { current ->
            val next = current.copy(
                addressLine = primaryLine.ifBlank { current.addressLine },
                localityLine = locality.ifBlank { current.localityLine },
                villageOrWard = address.subLocality?.trim().orEmpty().ifBlank { current.villageOrWard },
                talukOrSubDistrict = address.locality?.trim().orEmpty().ifBlank { current.talukOrSubDistrict },
                district = address.subAdminArea?.trim().orEmpty().ifBlank { current.district },
                state = address.adminArea?.trim().orEmpty().ifBlank { current.state },
                postalCode = address.postalCode?.trim().orEmpty().ifBlank { current.postalCode },
                countryName = address.countryName?.trim().orEmpty().ifBlank { current.countryName },
            )
            updatedSnapshot = next
            next
        }
        updatedSnapshot?.let { persistGeocodeCache(lat, lng, it) }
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
            withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
                runCatching {
                    val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        suspendCancellableCoroutine { cont ->
                            activeGeocoder.getFromLocation(
                                lat,
                                lng,
                                1,
                                object : Geocoder.GeocodeListener {
                                    override fun onGeocode(addresses: MutableList<Address>) {
                                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                                    }

                                    override fun onError(errorMessage: String?) {
                                        if (cont.isActive) cont.resume(null)
                                    }
                                },
                            )
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        activeGeocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                    }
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
            } ?: ("" to "")
        }
}
