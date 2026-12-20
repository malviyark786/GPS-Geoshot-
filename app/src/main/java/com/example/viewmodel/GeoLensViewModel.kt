package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.CameraFlashMode
import com.example.data.CoordinateFormat
import com.example.data.GalleryDateEngine
import com.example.data.GallerySortOrder
import com.example.data.GeoLensDatabase
import com.example.data.GeoPhotoRepository
import com.example.data.GpsPhotoEntity
import com.example.data.GpsTelemetry
import com.example.data.PhotoDateGroup
import com.example.data.StampConfig
import com.example.data.StampPreferencesRepository
import com.example.data.StampStyle
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.example.firebase.CloudGeoPhoto
import com.example.firebase.CloudGeoRepository
import com.example.firebase.CloudSyncUiState
import com.example.firebase.FirestoreErrorHandler
import com.example.firebase.OperationType
import com.example.service.GisExportFormat
import com.example.service.GisTrackExporter
import com.example.service.GpsSettingsHelper
import com.example.service.LocationCompassTracker
import com.example.service.PhotoShareExportHelper
import com.example.service.StampImageProcessor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executor

sealed interface GeoLensEvent {
    data class PhotoSaved(
        val photoId: Long,
        val message: String,
        val autoOpen: Boolean = false,
    ) : GeoLensEvent
    data class PhotoExported(val message: String) : GeoLensEvent
    data class Error(val message: String) : GeoLensEvent
    data class Info(val message: String) : GeoLensEvent
}

data class CameraControlsState(
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val flashMode: Int = ImageCapture.FLASH_MODE_AUTO,
    val showGrid: Boolean = true,
    val showHorizonLevel: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val autoPreviewAfterCapture: Boolean = false,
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

class GeoLensViewModel(
    application: Application,
    private val currentUserId: String?,
    private val cloudRepository: CloudGeoRepository,
) : AndroidViewModel(application) {

    private val isCloudSignedIn: Boolean
        get() = !currentUserId.isNullOrBlank()

    // Serializes full-resolution bitmap decode & stamp work so rapid burst shooting
    // keeps the shutter instant while preventing concurrent ARGB_8888 heap OOM spikes.
    private val captureProcessingMutex = Mutex()

    companion object {
        fun factory(
            application: Application,
            currentUserId: String?,
            cloudRepository: CloudGeoRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GeoLensViewModel(
                    application = application,
                    currentUserId = currentUserId,
                    cloudRepository = cloudRepository,
                )
            }
        }
    }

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

    private var settingsSyncJob: Job? = null
    private var manualSyncJob: Job? = null
    @Volatile
    private var suppressNextCloudSettingsPush = false

    val cloudSyncState: StateFlow<CloudSyncUiState> = if (currentUserId.isNullOrBlank()) {
        MutableStateFlow<CloudSyncUiState>(CloudSyncUiState.GuestLocalOnly).asStateFlow()
    } else {
        cloudRepository
            .observeCloudPhotos(currentUserId)
            .map<List<CloudGeoPhoto>, CloudSyncUiState> { photos ->
                CloudSyncUiState.Synced(
                    syncedPhotoCount = photos.size,
                    lastSyncedMillis = System.currentTimeMillis(),
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError != null) {
                    FirestoreErrorHandler.handleFirestoreError(
                        firestoreError,
                        OperationType.LIST,
                        "users/$currentUserId/geo_photos",
                    )
                    emit(CloudSyncUiState.Error(firestoreError.localizedMessage ?: "Cloud sync unavailable"))
                } else if (error is CancellationException) {
                    throw error
                } else {
                    FirestoreErrorHandler.handleFirestoreError(
                        error as? Exception ?: RuntimeException(error),
                        OperationType.LIST,
                        "users/$currentUserId/geo_photos",
                    )
                    emit(CloudSyncUiState.Error(error.localizedMessage ?: "Cloud sync unavailable"))
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = CloudSyncUiState.Syncing,
            )
    }

    private val _isManualSyncing = MutableStateFlow(false)
    val isManualSyncing: StateFlow<Boolean> = _isManualSyncing.asStateFlow()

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

    /**
     * All photos grouped by capture date with the latest photo first (no filters).
     */
    val dateGroupedPhotos: StateFlow<List<PhotoDateGroup>> = allPhotos
        .map { photos ->
            GalleryDateEngine.groupPhotosByDate(
                photos = photos,
                sortOrder = GallerySortOrder.NEWEST_FIRST,
            )
        }
        .flowOn(Dispatchers.Default)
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
            var isFirstEmission = true
            preferencesRepository.stampConfig.collect { cfg ->
                if (isFirstEmission) {
                    isFirstEmission = false
                } else if (suppressNextCloudSettingsPush) {
                    suppressNextCloudSettingsPush = false
                } else {
                    scheduleStampConfigCloudSync(cfg)
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.cameraFlashMode.collect { savedFlash ->
                val targetMode = savedFlash.toImageCaptureFlashMode()
                if (_cameraControls.value.flashMode != targetMode) {
                    _cameraControls.update { it.copy(flashMode = targetMode) }
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.cameraGridEnabled.collect { enabled ->
                if (_cameraControls.value.showGrid != enabled) {
                    _cameraControls.update { it.copy(showGrid = enabled) }
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.cameraHorizonLevelEnabled.collect { enabled ->
                if (_cameraControls.value.showHorizonLevel != enabled) {
                    _cameraControls.update { it.copy(showHorizonLevel = enabled) }
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.hapticFeedbackEnabled.collect { enabled ->
                if (_cameraControls.value.hapticFeedbackEnabled != enabled) {
                    _cameraControls.update { it.copy(hapticFeedbackEnabled = enabled) }
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.autoPreviewAfterCapture.collect { enabled ->
                if (_cameraControls.value.autoPreviewAfterCapture != enabled) {
                    _cameraControls.update { it.copy(autoPreviewAfterCapture = enabled) }
                }
            }
        }
        // Upsert authenticated user profile and hydrate cloud Stamp Studio presets once per session
        val signedInUid = currentUserId
        if (!signedInUid.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                Firebase.auth.currentUser?.let { user ->
                    if (user.uid == signedInUid) {
                        cloudRepository.upsertUserProfile(user)
                    }
                }
                val cloudSettings = runCatching {
                    cloudRepository.observeStampSettings(signedInUid).firstOrNull()
                }.getOrNull()
                if (cloudSettings != null) {
                    suppressNextCloudSettingsPush = true
                    preferencesRepository.applyCloudStampConfig(cloudSettings.toStampConfig())
                }
            }
        }
        // Pre-warm custom stamp fonts off the main thread to eliminate first-capture font load delay
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { imageProcessor.warmUpFonts() }
        }
        // Pre-warm GPS & geocode cache immediately if permission and Location are already enabled
        val hasLocationPerm = ContextCompat.checkSelfPermission(
            application,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                application,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        if (hasLocationPerm && GpsSettingsHelper.isGpsEnabled(application)) {
            locationTracker.warmUpLocation()
        }
    }

    private fun scheduleStampConfigCloudSync(config: StampConfig) {
        if (!isCloudSignedIn) return
        settingsSyncJob?.cancel()
        settingsSyncJob = viewModelScope.launch(Dispatchers.IO) {
            delay(800L)
            cloudRepository.syncStampSettings(config)
        }
    }

    fun syncAllToCloud() {
        if (!isCloudSignedIn || _isManualSyncing.value) return
        manualSyncJob?.cancel()
        manualSyncJob = viewModelScope.launch(Dispatchers.IO) {
            _isManualSyncing.value = true
            try {
                Firebase.auth.currentUser?.let { user ->
                    if (user.uid == currentUserId) {
                        cloudRepository.upsertUserProfile(user)
                    }
                }
                val settingsResult = cloudRepository.syncStampSettings(stampConfig.value)
                val localPhotos = photoRepository.getAllPhotosSnapshot()
                var syncedCount = 0
                var failedCount = 0
                for (photo in localPhotos) {
                    val res = cloudRepository.syncPhoto(photo)
                    if (res.isSuccess) syncedCount++ else failedCount++
                }
                if (settingsResult.isSuccess && failedCount == 0) {
                    val msg = if (syncedCount == 1) {
                        "Synced 1 photo record & Stamp Studio settings to cloud"
                    } else {
                        "Synced $syncedCount photo records & Stamp Studio settings to cloud"
                    }
                    _events.emit(GeoLensEvent.Info(msg))
                } else {
                    _events.emit(
                        GeoLensEvent.Error("Partial cloud sync ($syncedCount synced, $failedCount failed)"),
                    )
                }
            } finally {
                _isManualSyncing.value = false
            }
        }
    }

    fun prepareForSignOut() {
        settingsSyncJob?.cancel()
        manualSyncJob?.cancel()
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
        setShowGrid(!_cameraControls.value.showGrid)
    }

    fun setShowGrid(enabled: Boolean) {
        _cameraControls.update { it.copy(showGrid = enabled) }
        viewModelScope.launch {
            preferencesRepository.updateCameraGridEnabled(enabled)
        }
    }

    fun toggleHorizonLevel() {
        setShowHorizonLevel(!_cameraControls.value.showHorizonLevel)
    }

    fun setShowHorizonLevel(enabled: Boolean) {
        _cameraControls.update { it.copy(showHorizonLevel = enabled) }
        viewModelScope.launch {
            preferencesRepository.updateCameraHorizonLevelEnabled(enabled)
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        _cameraControls.update { it.copy(hapticFeedbackEnabled = enabled) }
        viewModelScope.launch {
            preferencesRepository.updateHapticFeedbackEnabled(enabled)
        }
    }

    fun setAutoPreviewAfterCapture(enabled: Boolean) {
        _cameraControls.update { it.copy(autoPreviewAfterCapture = enabled) }
        viewModelScope.launch {
            preferencesRepository.updateAutoPreviewAfterCapture(enabled)
        }
    }

    private fun persistCapturedPhoto(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        telemetry: GpsTelemetry,
        config: StampConfig,
        digitalZoomRatio: Float,
        noteOverride: String? = null,
    ) {
        _cameraControls.update {
            it.copy(
                isCapturing = false,
                pendingSaves = it.pendingSaves + 1,
            )
        }

        viewModelScope.launch(Dispatchers.Default) {
            val result = runCatching {
                captureProcessingMutex.withLock {
                    photoRepository.saveCapturedPhoto(
                        jpegBytes = jpegBytes,
                        rotationDegrees = rotationDegrees,
                        mirrorHorizontal = mirrorHorizontal,
                        telemetry = telemetry,
                        config = config,
                        digitalZoomRatio = digitalZoomRatio,
                        noteOverride = noteOverride,
                    )
                }
            }
            _cameraControls.update {
                it.copy(pendingSaves = (it.pendingSaves - 1).coerceAtLeast(0))
            }
            result.onSuccess { saved ->
                if (isCloudSignedIn) {
                    viewModelScope.launch(Dispatchers.IO) {
                        cloudRepository.syncPhoto(saved)
                    }
                }
                _events.emit(
                    GeoLensEvent.PhotoSaved(
                        photoId = saved.id,
                        message = "Saved with GPS stamp",
                        autoOpen = _cameraControls.value.autoPreviewAfterCapture,
                    ),
                )
            }.onFailure { err ->
                _events.emit(
                    GeoLensEvent.Error(err.localizedMessage ?: "Failed to save GPS photo"),
                )
            }
        }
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

                    // Save immediately without prompting; unlock shutter right away while stamping & persisting asynchronously
                    persistCapturedPhoto(
                        jpegBytes = bytes,
                        rotationDegrees = rotation,
                        mirrorHorizontal = isFront,
                        telemetry = snapshotTelemetry,
                        config = snapshotConfig,
                        digitalZoomRatio = digitalZoomRatio,
                    )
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
        _cameraControls.update { it.copy(isCapturing = true) }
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
                _cameraControls.update { it.copy(isCapturing = false) }
                if (isCloudSignedIn) {
                    viewModelScope.launch(Dispatchers.IO) {
                        cloudRepository.syncPhoto(saved)
                    }
                }
                _events.emit(
                    GeoLensEvent.PhotoSaved(
                        photoId = saved.id,
                        message = "Imported photo stamped with GPS",
                        autoOpen = true,
                    ),
                )
            }.onFailure { err ->
                _cameraControls.update { it.copy(isCapturing = false) }
                _events.emit(
                    GeoLensEvent.Error(err.localizedMessage ?: "Failed to stamp selected photo"),
                )
            }
        }
    }

    fun savePhotoNote(photoId: Long, note: String) {
        viewModelScope.launch {
            val trimmed = note.trim()
            photoRepository.updateNote(photoId, trimmed)
            val updated = photoRepository.getPhotoById(photoId)
            if (updated != null && isCloudSignedIn) {
                launch(Dispatchers.IO) {
                    cloudRepository.updatePhotoNote(updated, trimmed)
                }
            }
            _events.emit(GeoLensEvent.Info("Field note saved"))
        }
    }

    fun deletePhoto(photoId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val deleted = photoRepository.deletePhoto(photoId)
            if (deleted != null && isCloudSignedIn) {
                launch(Dispatchers.IO) {
                    cloudRepository.deleteCloudPhoto(deleted)
                }
            }
            onDeleted()
            _events.emit(GeoLensEvent.Info("Photo deleted"))
        }
    }

    fun deletePhotos(photoIds: Set<Long>, onCompleted: () -> Unit = {}) {
        if (photoIds.isEmpty()) return
        viewModelScope.launch {
            val deletedList = photoRepository.deletePhotos(photoIds)
            if (deletedList.isNotEmpty() && isCloudSignedIn) {
                launch(Dispatchers.IO) {
                    deletedList.forEach { entity ->
                        cloudRepository.deleteCloudPhoto(entity)
                    }
                }
            }
            onCompleted()
            val label = if (photoIds.size == 1) "1 photo deleted" else "${photoIds.size} photos deleted"
            _events.emit(GeoLensEvent.Info(label))
        }
    }

    fun exportPhotoToDevice(photo: GpsPhotoEntity) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            try {
                PhotoShareExportHelper.exportPhotoToDeviceGallery(getApplication(), photo)
                    .onSuccess { msg -> _events.emit(GeoLensEvent.PhotoExported(msg)) }
                    .onFailure { err ->
                        _events.emit(GeoLensEvent.Error(err.localizedMessage ?: "Failed to export photo"))
                    }
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun exportPhotoToUri(photo: GpsPhotoEntity, destinationUri: Uri) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            try {
                PhotoShareExportHelper.exportPhotoToDocumentUri(getApplication(), photo, destinationUri)
                    .onSuccess { msg -> _events.emit(GeoLensEvent.PhotoExported(msg)) }
                    .onFailure { err ->
                        _events.emit(GeoLensEvent.Error(err.localizedMessage ?: "Failed to save photo"))
                    }
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun exportGisToUri(
        destinationUri: Uri,
        photos: List<GpsPhotoEntity>,
        format: GisExportFormat,
        documentTitle: String,
        includeTrack: Boolean,
    ) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            try {
                GisTrackExporter.writeGisToUri(
                    context = getApplication(),
                    destinationUri = destinationUri,
                    photos = photos,
                    format = format,
                    documentTitle = documentTitle,
                    includeTrack = includeTrack,
                ).onSuccess { count ->
                    val ptsLabel = if (count == 1) "1 GPS point" else "$count GPS points"
                    _events.emit(GeoLensEvent.PhotoExported("Saved ${format.displayLabel} ($ptsLabel)"))
                }.onFailure { err ->
                    _events.emit(GeoLensEvent.Error(err.localizedMessage ?: "Failed to save GIS file"))
                }
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun notifyGisShared(format: GisExportFormat, count: Int) {
        viewModelScope.launch {
            val ptsLabel = if (count == 1) "1 GPS point" else "$count GPS points"
            _events.emit(GeoLensEvent.PhotoExported("Exported ${format.displayLabel} ($ptsLabel)"))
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

    fun setShowRevenueDetails(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateShowRevenueDetails(enabled)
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
