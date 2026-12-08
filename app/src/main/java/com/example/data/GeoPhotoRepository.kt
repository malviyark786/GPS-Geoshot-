package com.example.data

import android.content.Context
import android.net.Uri
import com.example.service.LocationCompassTracker
import com.example.service.StampImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class GeoPhotoRepository(
    private val context: Context,
    private val dao: GpsPhotoDao,
    private val imageProcessor: StampImageProcessor,
    private val locationTracker: LocationCompassTracker,
) {
    val allPhotos: Flow<List<GpsPhotoEntity>> = dao.observeAllPhotos()

    fun observePhoto(id: Long): Flow<GpsPhotoEntity?> = dao.observePhotoById(id)

    suspend fun saveCapturedPhoto(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        telemetry: GpsTelemetry,
        config: StampConfig,
        digitalZoomRatio: Float = 1f,
    ): GpsPhotoEntity {
        val saved = imageProcessor.stampAndSaveCapturedJpeg(
            jpegBytes = jpegBytes,
            rotationDegrees = rotationDegrees,
            mirrorHorizontal = mirrorHorizontal,
            telemetry = telemetry,
            config = config,
            digitalZoomRatio = digitalZoomRatio,
        )
        val (resolvedCity, resolvedRegion) = GallerySearchEngine.resolveCityAndRegion(saved.telemetry)
        val entity = GpsPhotoEntity(
            mediaUri = saved.uri,
            displayName = saved.displayName,
            latitude = saved.telemetry.latitude,
            longitude = saved.telemetry.longitude,
            altitudeMeters = saved.telemetry.altitudeMeters,
            accuracyMeters = saved.telemetry.accuracyMeters,
            headingDegrees = saved.telemetry.headingDegrees,
            addressLine = saved.telemetry.addressLine,
            localityLine = saved.telemetry.localityLine,
            city = resolvedCity,
            region = resolvedRegion,
            surveyNumber = resolveEffectiveSurveyNumber(saved.telemetry, config),
            note = config.customTag.takeIf { config.showCustomTag } ?: "",
            stampStyle = config.style.name,
            capturedAtMillis = saved.telemetry.timestampMillis,
        )
        val newId = dao.insertPhoto(entity)
        return entity.copy(id = newId)
    }

    suspend fun stampAndImportExistingPhoto(
        sourceUri: Uri,
        fallbackTelemetry: GpsTelemetry,
        config: StampConfig,
    ): GpsPhotoEntity {
        val saved = imageProcessor.stampAndSaveImportedUri(
            sourceUri = sourceUri,
            fallbackTelemetry = fallbackTelemetry,
            config = config,
            reverseGeocode = { lat, lng -> locationTracker.reverseGeocodeOnce(lat, lng) },
            lookupSurvey = { lat, lng -> locationTracker.lookupSurveyOnce(lat, lng, config) },
        )
        val (resolvedCity, resolvedRegion) = GallerySearchEngine.resolveCityAndRegion(saved.telemetry)
        val entity = GpsPhotoEntity(
            mediaUri = saved.uri,
            displayName = saved.displayName,
            latitude = saved.telemetry.latitude,
            longitude = saved.telemetry.longitude,
            altitudeMeters = saved.telemetry.altitudeMeters,
            accuracyMeters = saved.telemetry.accuracyMeters,
            headingDegrees = saved.telemetry.headingDegrees,
            addressLine = saved.telemetry.addressLine,
            localityLine = saved.telemetry.localityLine,
            city = resolvedCity,
            region = resolvedRegion,
            surveyNumber = resolveEffectiveSurveyNumber(saved.telemetry, config),
            note = config.customTag.takeIf { config.showCustomTag } ?: "",
            stampStyle = config.style.name,
            capturedAtMillis = saved.telemetry.timestampMillis,
        )
        val newId = dao.insertPhoto(entity)
        return entity.copy(id = newId)
    }

    suspend fun updateNote(photoId: Long, note: String) {
        dao.updateNote(photoId, note.trim())
    }

    suspend fun deletePhoto(photoId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getPhotoById(photoId)
        if (existing != null) {
            deleteMediaFile(existing.mediaUri)
        }
        dao.deletePhotoById(photoId)
    }

    suspend fun deletePhotos(photoIds: Set<Long>) = withContext(Dispatchers.IO) {
        if (photoIds.isEmpty()) return@withContext
        val idList = photoIds.toList()
        val existingList = dao.getPhotosByIds(idList)
        existingList.forEach { entity ->
            deleteMediaFile(entity.mediaUri)
        }
        dao.deletePhotosByIds(idList)
    }

    private fun deleteMediaFile(mediaUri: String) {
        runCatching {
            val parsed = Uri.parse(mediaUri)
            if (parsed.scheme == "content") {
                context.contentResolver.delete(parsed, null, null)
            } else if (parsed.scheme == "file" && parsed.path != null) {
                File(parsed.path!!).delete()
            }
        }
    }
}
