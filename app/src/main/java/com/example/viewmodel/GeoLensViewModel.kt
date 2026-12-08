package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CameraFlashMode
import com.example.data.CoordinateFormat
import com.example.data.CoordinateSearchFilter
import com.example.data.CoordinateSearchRadius
import com.example.data.GallerySearchEngine
import com.example.data.GallerySearchResult
import com.example.data.GallerySearchScope
import com.example.data.GeoLensDatabase
import com.example.data.GeoPhotoRepository
import com.example.data.GpsPhotoEntity
import com.example.data.GpsTelemetry
import com.example.data.LocationFilterFacet
import com.example.data.StampConfig
import com.example.data.StampPreferencesRepository
import com.example.data.StampStyle
import com.example.data.SurveySearchRadius
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.example.service.LocationCompassTracker
import com.example.service.PhotoShareExportHelper
import com.example.service.StampImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

sealed interface GeoLensEvent {
    data class PhotoSaved(val photoId: Long, val message: String) : GeoLensEvent
    data class Error(val message: String) : GeoLensEvent
    data class Info(val message: String) : GeoLensEvent
}

data class CameraControlsState(
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val flashMode: Int = ImageCapture.FLASH_MODE_AUTO,
    val showGrid: Boolean = true,
    val isCapturing: Boolean = false,
    val pendingSaves: Int = 0,
)

fun CameraFlashMode.toImageCaptureFlashMode(): Int = when (this) {
    CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
    CameraFlashMode.ON -> ImageCapture.FLASH_MODE_ON
    CameraFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
}

fun Int.toCameraFlashMode(): CameraFlashMode = when (this) {
    ImageCapture.FLASH_MODE_ON -> CameraFlashMode.ON
    ImageCapture.FLASH_MODE_OFF -> CameraFlashMode.OFF
    else -> CameraFlashMode.AUTO
}

enum class GalleryFilter(val label: String) {
    ALL("All"),
    GPS_TAGGED("GPS Tagged"),
    SURVEY_TAGGED("Survey No."),
}

private data class GalleryQueryCriteria(
    val query: String,
    val scope: GallerySearchScope,
    val locationFacet: LocationFilterFacet?,
    val coordinateFilter: CoordinateSearchFilter?,
    val defaultCoordinateRadius: CoordinateSearchRadius,
)

class GeoLensViewModel(application: Application) : AndroidViewModel(application) {

    private val database = GeoLensDatabase.getInstance(application)
    private val preferencesRepository = StampPreferencesRepository(application)
    private val locationTracker = LocationCompassTracker(application)
    private val imageProcessor = StampImageProcessor(application)
    private val photoRepository = GeoPhotoRepository(
        context = application,
        dao = database.gpsPhotoDao(),
        imageProcessor = imageProcessor,
        locationTracker = locationTracker,
    )

    val liveTelemetry: StateFlow<GpsTelemetry> = locationTracker.telemetry

    /**
     * Emits only when GPS coordinates change (ignoring 1Hz clock ticks & compass rotation),
     * preventing unnecessary recompositions on screens like Gallery that only need lat/lng.
     */
    val currentCoordinates: StateFlow<Pair<Double, Double>?> = liveTelemetry
        .map { telemetry ->
            val lat = telemetry.latitude
            val lng = telemetry.longitude
            if (lat != null && lng != null) lat to lng else null
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    val stampConfig: StateFlow<StampConfig> = preferencesRepository.stampConfig
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = StampConfig(),
        )

    val allPhotos: StateFlow<List<GpsPhotoEntity>> = photoRepository.allPhotos
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    /**
     * Lightweight single-item projection for the Camera shutter thumbnail so CameraScreen
     * does not recompose when older gallery items are edited or removed.
     */
    val latestPhoto: StateFlow<GpsPhotoEntity?> = allPhotos
        .map { it.firstOrNull() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchScope = MutableStateFlow(GallerySearchScope.ALL)
    val searchScope: StateFlow<GallerySearchScope> = _searchScope.asStateFlow()

    private val _galleryFilter = MutableStateFlow(GalleryFilter.ALL)
    val galleryFilter: StateFlow<GalleryFilter> = _galleryFilter.asStateFlow()

    private val _selectedLocationFacet = MutableStateFlow<LocationFilterFacet?>(null)
    val selectedLocationFacet: StateFlow<LocationFilterFacet?> = _selectedLocationFacet.asStateFlow()

    private val _coordinateFilter = MutableStateFlow<CoordinateSearchFilter?>(null)
    val coordinateFilter: StateFlow<CoordinateSearchFilter?> = _coordinateFilter.asStateFlow()

    private val _coordinateSearchRadius = MutableStateFlow(CoordinateSearchRadius.R_1KM)
    val coordinateSearchRadius: StateFlow<CoordinateSearchRadius> = _coordinateSearchRadius.asStateFlow()

    val locationFacets: StateFlow<List<LocationFilterFacet>> = allPhotos
        .map { photos -> GallerySearchEngine.extractLocationFacets(photos) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val queryCriteriaFlow = combine(
        _searchQuery,
        _searchScope,
        _selectedLocationFacet,
        _coordinateFilter,
        _coordinateSearchRadius,
    ) { query, scope, facet, coordFilter, coordRadius ->
        GalleryQueryCriteria(
            query = query,
            scope = scope,
            locationFacet = facet,
            coordinateFilter = coordFilter,
            defaultCoordinateRadius = coordRadius,
        )
    }

    val gallerySearchResult: StateFlow<GallerySearchResult> = combine(
        allPhotos,
        _galleryFilter,
        queryCriteriaFlow,
    ) { photos, filter, criteria ->
        val categoryFiltered = when (filter) {
            GalleryFilter.ALL -> photos
            GalleryFilter.GPS_TAGGED -> photos.filter { it.latitude != null && it.longitude != null }
            GalleryFilter.SURVEY_TAGGED -> photos.filter { it.surveyNumber.isNotBlank() }
        }
        GallerySearchEngine.searchAndFilter(
            photos = categoryFiltered,
            query = criteria.query,
            scope = criteria.scope,
            selectedLocationFacet = criteria.locationFacet,
            explicitCoordinateFilter = criteria.coordinateFilter,
            defaultCoordinateRadius = criteria.defaultCoordinateRadius,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = GallerySearchResult(photos = emptyList()),
        )

    val filteredPhotos: StateFlow<List<GpsPhotoEntity>> = gallerySearchResult
        .map { it.photos }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val _cameraControls = MutableStateFlow(CameraControlsState())
    val cameraControls: StateFlow<CameraControlsState> = _cameraControls.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _events = MutableSharedFlow<GeoLensEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<GeoLensEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.stampConfig.collect { cfg ->
                locationTracker.updateLookupConfig(
                    autoEnabled = cfg.showSurveyNumber && cfg.autoFetchSurveyNumber,
                    radiusMeters = cfg.surveySearchRadius.meters,
                    includePlotFallback = cfg.includePlotRefFallback,
                    customEndpoint = cfg.customGisEndpoint,
                )
            }
        }
        viewModelScope.launch {
            preferencesRepository.cameraFlashMode.collect { savedFlash ->
                val targetMode = savedFlash.toImageCaptureFlashMode()
                if (_cameraControls.value.flashMode != targetMode) {
                    _cameraControls.value = _cameraControls.value.copy(flashMode = targetMode)
                }
            }
        }
        // Pre-warm custom stamp fonts off the main thread to eliminate first-capture font load delay
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { imageProcessor.warmUpFonts() }
        }
    }

    fun startLocationTracking() {
        locationTracker.startLocationUpdates()
    }

    fun stopLocationTracking() {
        locationTracker.stopLocationUpdates()
    }

    fun refreshGpsFix() {
        locationTracker.requestImmediateFix()
    }

    fun refreshSurveyNumber() {
        locationTracker.forceRefreshSurveyNumber()
    }

    fun startCompass() {
        locationTracker.startCompass()
    }

    fun stopCompass() {
        locationTracker.stopCompass()
    }

    fun startClockTicker() {
        locationTracker.startClockTicker()
    }

    fun stopClockTicker() {
        locationTracker.stopClockTicker()
    }

    fun toggleLensFacing() {
        _cameraControls.value = _cameraControls.value.copy(
            lensFacing = if (_cameraControls.value.lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            },
        )
    }

    fun setFlashMode(mode: CameraFlashMode) {
        _cameraControls.value = _cameraControls.value.copy(
            flashMode = mode.toImageCaptureFlashMode(),
        )
        viewModelScope.launch {
            preferencesRepository.updateCameraFlashMode(mode)
        }
    }

    fun cycleFlashMode() {
        val nextMode = _cameraControls.value.flashMode.toCameraFlashMode().next()
        setFlashMode(nextMode)
    }

    fun toggleGrid() {
        _cameraControls.value = _cameraControls.value.copy(
            showGrid = !_cameraControls.value.showGrid,
        )
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchScope(scope: GallerySearchScope) {
        _searchScope.value = scope
    }

    fun setGalleryFilter(filter: GalleryFilter) {
        _galleryFilter.value = filter
    }

    fun toggleLocationFacet(facet: LocationFilterFacet) {
        _selectedLocationFacet.update { current ->
            if (current != null &&
                current.kind == facet.kind &&
                current.name.equals(facet.name, ignoreCase = true)
            ) {
                null
            } else {
                facet
            }
        }
    }

    fun setCoordinateFilter(latitude: Double, longitude: Double, radius: CoordinateSearchRadius) {
        _coordinateSearchRadius.value = radius
        _coordinateFilter.value = CoordinateSearchFilter(
            latitude = latitude,
            longitude = longitude,
            radius = radius,
        )
    }

    fun setCoordinateSearchRadius(radius: CoordinateSearchRadius) {
        _coordinateSearchRadius.value = radius
        _coordinateFilter.update { current -> current?.copy(radius = radius) }
    }

    fun clearCoordinateFilter() {
        _coordinateFilter.value = null
    }

    fun clearAllGalleryFilters() {
        _searchQuery.value = ""
        _searchScope.value = GallerySearchScope.ALL
        _galleryFilter.value = GalleryFilter.ALL
        _selectedLocationFacet.value = null
        _coordinateFilter.value = null
    }

    fun observePhoto(photoId: Long): Flow<GpsPhotoEntity?> = photoRepository.observePhoto(photoId)

    fun captureStampedPhoto(
        imageCapture: ImageCapture,
        executor: Executor,
        hasFlashUnit: Boolean = true,
        digitalZoomRatio: Float = 1f,
    ) {
        if (_cameraControls.value.isCapturing) return
        _cameraControls.update { it.copy(isCapturing = true) }

        val snapshotTelemetry = liveTelemetry.value.copy(timestampMillis = System.currentTimeMillis())
        val snapshotConfig = stampConfig.value
        val isFront = _cameraControls.value.lensFacing == CameraSelector.LENS_FACING_FRONT
        val effectiveFlashMode = if (hasFlashUnit) {
            _cameraControls.value.flashMode
        } else {
            ImageCapture.FLASH_MODE_OFF
        }
        imageCapture.flashMode = effectiveFlashMode

        imageCapture.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val rotation = image.imageInfo.rotationDegrees
                    val buffer = image.planes[0].buffer
                    buffer.rewind()
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    image.close()

                    // Unlock shutter immediately once hardware frame is captured; stamp & persist asynchronously
                    _cameraControls.update {
                        it.copy(
                            isCapturing = false,
                            pendingSaves = it.pendingSaves + 1,
                        )
                    }

                    viewModelScope.launch(Dispatchers.Default) {
                        val result = runCatching {
                            photoRepository.saveCapturedPhoto(
                                jpegBytes = bytes,
                                rotationDegrees = rotation,
                                mirrorHorizontal = isFront,
                                telemetry = snapshotTelemetry,
                                config = snapshotConfig,
                                digitalZoomRatio = digitalZoomRatio,
                            )
                        }
                        _cameraControls.update {
                            it.copy(pendingSaves = (it.pendingSaves - 1).coerceAtLeast(0))
                        }
                        result.onSuccess { saved ->
                            _events.emit(GeoLensEvent.PhotoSaved(saved.id, "Saved with GPS stamp"))
                        }.onFailure { err ->
                            _events.emit(
                                GeoLensEvent.Error(err.localizedMessage ?: "Failed to save GPS photo"),
                            )
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    _cameraControls.update { it.copy(isCapturing = false) }
                    viewModelScope.launch {
                        _events.emit(
                            GeoLensEvent.Error(exception.localizedMessage ?: "Camera capture failed"),
                        )
                    }
                }
            },
        )
    }

    fun importAndStampPhoto(sourceUri: Uri) {
        if (_cameraControls.value.isCapturing) return
        _cameraControls.value = _cameraControls.value.copy(isCapturing = true)
        val snapshotTelemetry = liveTelemetry.value.copy(timestampMillis = System.currentTimeMillis())
        val snapshotConfig = stampConfig.value

        viewModelScope.launch {
            runCatching {
                photoRepository.stampAndImportExistingPhoto(
                    sourceUri = sourceUri,
                    fallbackTelemetry = snapshotTelemetry,
                    config = snapshotConfig,
                )
            }.onSuccess { saved ->
                _cameraControls.value = _cameraControls.value.copy(isCapturing = false)
                _events.emit(GeoLensEvent.PhotoSaved(saved.id, "Imported photo stamped with GPS"))
            }.onFailure { err ->
                _cameraControls.value = _cameraControls.value.copy(isCapturing = false)
                _events.emit(
                    GeoLensEvent.Error(err.localizedMessage ?: "Failed to stamp selected photo"),
                )
            }
        }
    }

    fun savePhotoNote(photoId: Long, note: String) {
        viewModelScope.launch {
            photoRepository.updateNote(photoId, note)
            _events.emit(GeoLensEvent.Info("Field note saved"))
        }
    }

    fun deletePhoto(photoId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            photoRepository.deletePhoto(photoId)
            onDeleted()
            _events.emit(GeoLensEvent.Info("Photo deleted"))
        }
    }

    fun deletePhotos(photoIds: Set<Long>, onCompleted: () -> Unit = {}) {
        if (photoIds.isEmpty()) return
        viewModelScope.launch {
            photoRepository.deletePhotos(photoIds)
            onCompleted()
            val label = if (photoIds.size == 1) "1 photo deleted" else "${photoIds.size} photos deleted"
            _events.emit(GeoLensEvent.Info(label))
        }
    }

    fun exportPhotoToDevice(photo: GpsPhotoEntity) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            PhotoShareExportHelper.exportPhotoToDeviceGallery(getApplication(), photo)
                .onSuccess { msg -> _events.emit(GeoLensEvent.Info(msg)) }
                .onFailure { err ->
                    _events.emit(GeoLensEvent.Error(err.localizedMessage ?: "Failed to export photo"))
                }
            _isExporting.value = false
        }
    }

    fun exportPhotoToUri(photo: GpsPhotoEntity, destinationUri: Uri) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            PhotoShareExportHelper.exportPhotoToDocumentUri(getApplication(), photo, destinationUri)
                .onSuccess { msg -> _events.emit(GeoLensEvent.Info(msg)) }
                .onFailure { err ->
                    _events.emit(GeoLensEvent.Error(err.localizedMessage ?: "Failed to save photo"))
                }
            _isExporting.value = false
        }
    }

    // Stamp Studio Preferences
    fun setStampStyle(style: StampStyle) = viewModelScope.launch {
        preferencesRepository.updateStyle(style)
    }

    fun setCoordinateFormat(format: CoordinateFormat) = viewModelScope.launch {
        preferencesRepository.updateCoordinateFormat(format)
    }

    fun setUnitSystem(unitSystem: UnitSystem) = viewModelScope.launch {
        preferencesRepository.updateUnitSystem(unitSystem)
    }

    fun setShowCoordinates(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowCoordinates(enabled)
    }

    fun setShowAddress(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowAddress(enabled)
    }

    fun setShowAltitude(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowAltitude(enabled)
    }

    fun setShowCompass(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowCompass(enabled)
    }

    fun setShowAccuracy(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowAccuracy(enabled)
    }

    fun setShowTimestamp(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowTimestamp(enabled)
    }

    fun setTimestampFormat(format: TimestampFormat) = viewModelScope.launch {
        preferencesRepository.updateTimestampFormat(format)
    }

    fun setShowSurveyNumber(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowSurveyNumber(enabled)
    }

    fun setAutoFetchSurveyNumber(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateAutoFetchSurveyNumber(enabled)
    }

    fun setSurveyNumber(surveyNumber: String) = viewModelScope.launch {
        preferencesRepository.updateSurveyNumber(surveyNumber)
    }

    fun setSurveySubDivision(subDivision: String) = viewModelScope.launch {
        preferencesRepository.updateSurveySubDivision(subDivision)
    }

    fun setSurveyVillageOverride(village: String) = viewModelScope.launch {
        preferencesRepository.updateSurveyVillageOverride(village)
    }

    fun setSurveySearchRadius(radius: SurveySearchRadius) = viewModelScope.launch {
        preferencesRepository.updateSurveySearchRadius(radius)
    }

    fun setIncludePlotRefFallback(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateIncludePlotRefFallback(enabled)
    }

    fun setShowRevenueDetails(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowRevenueDetails(enabled)
    }

    fun setCustomGisEndpoint(endpoint: String) = viewModelScope.launch {
        preferencesRepository.updateCustomGisEndpoint(endpoint)
    }

    fun setShowCustomTag(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowCustomTag(enabled)
    }

    fun setCustomTag(tag: String) = viewModelScope.launch {
        preferencesRepository.updateCustomTag(tag)
    }

    override fun onCleared() {
        locationTracker.release()
        super.onCleared()
    }
}
