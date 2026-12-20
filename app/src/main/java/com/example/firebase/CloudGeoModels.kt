package com.example.firebase

import androidx.annotation.Keep
import com.example.data.CoordinateFormat
import com.example.data.StampConfig
import com.example.data.StampStyle
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudGeoPhoto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localPhotoId: Long = 0L,
    val displayName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Double? = null,
    val headingDegrees: Double = 0.0,
    val addressLine: String = "",
    val localityLine: String = "",
    val city: String = "",
    val region: String = "",
    val surveyNumber: String = "",
    val note: String = "",
    val stampStyle: String = StampStyle.FIELD_CARD.name,
    val capturedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudStampSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val style: String = StampStyle.FIELD_CARD.name,
    val coordinateFormat: String = CoordinateFormat.DECIMAL.name,
    val unitSystem: String = UnitSystem.METRIC.name,
    val showCoordinates: Boolean = true,
    val showAddress: Boolean = true,
    val showAltitude: Boolean = true,
    val showCompass: Boolean = true,
    val showAccuracy: Boolean = true,
    val showTimestamp: Boolean = true,
    val timestampFormat: String = TimestampFormat.FULL_DAY_TZ.name,
    val showSurveyNumber: Boolean = false,
    val autoFetchSurveyNumber: Boolean = false,
    val surveyNumber: String = "",
    val surveySubDivision: String = "",
    val surveyVillageOverride: String = "",
    val surveySearchRadius: String = "MEDIUM",
    val includePlotRefFallback: Boolean = false,
    val showRevenueDetails: Boolean = true,
    val customGisEndpoint: String = "",
    val showCustomTag: Boolean = false,
    val customTag: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toStampConfig(): StampConfig = StampConfig(
        style = StampStyle.entries.firstOrNull { it.name == style } ?: StampStyle.FIELD_CARD,
        coordinateFormat = CoordinateFormat.entries.firstOrNull { it.name == coordinateFormat } ?: CoordinateFormat.DECIMAL,
        unitSystem = UnitSystem.entries.firstOrNull { it.name == unitSystem } ?: UnitSystem.METRIC,
        showCoordinates = showCoordinates,
        showAddress = showAddress,
        showAltitude = showAltitude,
        showCompass = showCompass,
        showAccuracy = showAccuracy,
        showTimestamp = showTimestamp,
        timestampFormat = TimestampFormat.entries.firstOrNull { it.name == timestampFormat } ?: TimestampFormat.FULL_DAY_TZ,
        showRevenueDetails = showRevenueDetails,
        showCustomTag = showCustomTag,
        customTag = customTag,
    )
}

sealed interface CloudSyncUiState {
    data object GuestLocalOnly : CloudSyncUiState
    data object Syncing : CloudSyncUiState
    data class Synced(
        val syncedPhotoCount: Int,
        val lastSyncedMillis: Long? = null,
    ) : CloudSyncUiState
    data class Error(val message: String) : CloudSyncUiState
}
