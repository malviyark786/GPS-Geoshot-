package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gps_photos",
    indices = [Index(value = ["capturedAtMillis"])],
)
data class GpsPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaUri: String,
    val displayName: String,
    val latitude: Double?,
    val longitude: Double?,
    val altitudeMeters: Double?,
    val accuracyMeters: Float?,
    val headingDegrees: Float,
    val addressLine: String,
    val localityLine: String,
    val city: String = "",
    val region: String = "",
    val surveyNumber: String = "",
    val note: String,
    val stampStyle: String,
    val capturedAtMillis: Long,
)
