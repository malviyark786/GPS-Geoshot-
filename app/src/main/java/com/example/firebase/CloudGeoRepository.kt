package com.example.firebase

import android.content.Context
import com.example.R
import com.example.data.GpsPhotoEntity
import com.example.data.StampConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudGeoRepository(
    private val db: FirebaseFirestore,
) {
    companion object {
        private const val COLLECTION_USERS = "users"
        private const val SUBCOLLECTION_GEO_PHOTOS = "geo_photos"
        private const val SUBCOLLECTION_SETTINGS = "settings"
        private const val DOC_STAMP_CONFIG = "stamp_config"

        fun createDatabase(context: Context): FirebaseFirestore {
            val databaseId = context.getString(R.string.firestore_database_id)
            return FirebaseFirestore.getInstance(databaseId)
        }

        fun photoDocId(photo: GpsPhotoEntity): String =
            "photo_${photo.capturedAtMillis.coerceAtLeast(0L)}_${photo.id.coerceAtLeast(0L)}"
    }

    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in to access Firestore")

    private fun userDocRef(uid: String) =
        db.collection(COLLECTION_USERS).document(uid)

    private fun photosCollection(uid: String) =
        userDocRef(uid).collection(SUBCOLLECTION_GEO_PHOTOS)

    private fun stampSettingsDocRef(uid: String) =
        userDocRef(uid).collection(SUBCOLLECTION_SETTINGS).document(DOC_STAMP_CONFIG)

    fun observeCloudPhotos(uid: String): Flow<List<CloudGeoPhoto>> {
        return photosCollection(uid)
            .orderBy("capturedAtMillis", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CloudGeoPhoto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
    }

    fun observeStampSettings(uid: String): Flow<CloudStampSettings?> {
        return stampSettingsDocRef(uid)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(CloudStampSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
    }

    suspend fun upsertUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "$COLLECTION_USERS/$uid"
        return try {
            val docRef = userDocRef(uid)
            val existing = docRef.get().await()
            val displayName = (user.displayName ?: "").take(120)
            val email = (user.email ?: "").take(200)
            val photoUrl = (user.photoUrl?.toString() ?: "").take(1024)

            if (!existing.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncPhoto(photo: GpsPhotoEntity): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, COLLECTION_USERS)
            return Result.failure(e)
        }

        val docId = photoDocId(photo)
        val path = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_GEO_PHOTOS/$docId"
        return try {
            val docRef = photosCollection(uid).document(docId)
            val existing = docRef.get().await()
            val safeDisplayName = photo.displayName.ifBlank { "GPS_GeoShot_Photo.jpg" }.take(200)
            val safeStampStyle = photo.stampStyle.ifBlank { "FIELD_CARD" }.take(64)
            val safeLatitude = photo.latitude?.takeIf { it.isFinite() && it in -90.0..90.0 }
            val safeLongitude = photo.longitude?.takeIf { it.isFinite() && it in -180.0..180.0 }
            val safeAltitude = photo.altitudeMeters?.takeIf { it.isFinite() && it in -1000.0..100000.0 }
            val safeAccuracy = photo.accuracyMeters?.toDouble()?.takeIf { it.isFinite() && it in 0.0..100000.0 }
            val safeHeading = photo.headingDegrees.toDouble()
                .takeIf { it.isFinite() }
                ?.let { ((it % 360.0) + 360.0) % 360.0 }
                ?: 0.0

            if (!existing.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "localPhotoId" to photo.id.coerceAtLeast(0L),
                    "displayName" to safeDisplayName,
                    "latitude" to safeLatitude,
                    "longitude" to safeLongitude,
                    "altitudeMeters" to safeAltitude,
                    "accuracyMeters" to safeAccuracy,
                    "headingDegrees" to safeHeading,
                    "addressLine" to photo.addressLine.take(300),
                    "localityLine" to photo.localityLine.take(200),
                    "city" to photo.city.take(120),
                    "region" to photo.region.take(120),
                    "surveyNumber" to photo.surveyNumber.take(120),
                    "note" to photo.note.take(2000),
                    "stampStyle" to safeStampStyle,
                    "capturedAtMillis" to photo.capturedAtMillis.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to safeDisplayName,
                    "addressLine" to photo.addressLine.take(300),
                    "localityLine" to photo.localityLine.take(200),
                    "city" to photo.city.take(120),
                    "region" to photo.region.take(120),
                    "surveyNumber" to photo.surveyNumber.take(120),
                    "note" to photo.note.take(2000),
                    "stampStyle" to safeStampStyle,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePhotoNote(photo: GpsPhotoEntity, note: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, COLLECTION_USERS)
            return Result.failure(e)
        }

        val docId = photoDocId(photo)
        val path = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_GEO_PHOTOS/$docId"
        return try {
            val docRef = photosCollection(uid).document(docId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                syncPhoto(photo.copy(note = note))
            } else {
                docRef.update(
                    mapOf(
                        "note" to note.take(2000),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudPhoto(photo: GpsPhotoEntity): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, COLLECTION_USERS)
            return Result.failure(e)
        }

        val docId = photoDocId(photo)
        val path = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_GEO_PHOTOS/$docId"
        return try {
            photosCollection(uid).document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncStampSettings(config: StampConfig): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, COLLECTION_USERS)
            return Result.failure(e)
        }

        val path = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_SETTINGS/$DOC_STAMP_CONFIG"
        return try {
            val docRef = stampSettingsDocRef(uid)
            val existing = docRef.get().await()
            val mutableFields = mapOf(
                "style" to config.style.name,
                "coordinateFormat" to config.coordinateFormat.name,
                "unitSystem" to config.unitSystem.name,
                "showCoordinates" to config.showCoordinates,
                "showAddress" to config.showAddress,
                "showAltitude" to config.showAltitude,
                "showCompass" to config.showCompass,
                "showAccuracy" to config.showAccuracy,
                "showTimestamp" to config.showTimestamp,
                "timestampFormat" to config.timestampFormat.name,
                "showSurveyNumber" to false,
                "autoFetchSurveyNumber" to false,
                "surveyNumber" to "",
                "surveySubDivision" to "",
                "surveyVillageOverride" to "",
                "surveySearchRadius" to "MEDIUM",
                "includePlotRefFallback" to false,
                "showRevenueDetails" to config.showRevenueDetails,
                "customGisEndpoint" to "",
                "showCustomTag" to config.showCustomTag,
                "customTag" to config.customTag.take(120),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            if (!existing.exists()) {
                val createPayload = mutableFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                docRef.update(mutableFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes all Firestore documents owned by the user (photo metadata,
     * stamp settings, and user profile). Device-local photos are never touched.
     */
    suspend fun deleteAllUserCloudData(uid: String): Result<Unit> {
        val path = "$COLLECTION_USERS/$uid"
        return try {
            val photoDocs = photosCollection(uid).get().await().documents
            photoDocs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            stampSettingsDocRef(uid).delete().await()
            userDocRef(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}

