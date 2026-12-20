package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GpsPhotoDao {
    @Query("SELECT * FROM gps_photos ORDER BY capturedAtMillis DESC")
    fun observeAllPhotos(): Flow<List<GpsPhotoEntity>>

    @Query("SELECT * FROM gps_photos ORDER BY capturedAtMillis DESC")
    suspend fun getAllPhotosSnapshot(): List<GpsPhotoEntity>

    @Query("SELECT * FROM gps_photos WHERE id = :id LIMIT 1")
    fun observePhotoById(id: Long): Flow<GpsPhotoEntity?>

    @Query("SELECT * FROM gps_photos WHERE id = :id LIMIT 1")
    suspend fun getPhotoById(id: Long): GpsPhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: GpsPhotoEntity): Long

    @Query("UPDATE gps_photos SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)

    @Query("SELECT * FROM gps_photos WHERE id IN (:ids)")
    suspend fun getPhotosByIds(ids: List<Long>): List<GpsPhotoEntity>

    @Query("DELETE FROM gps_photos WHERE id = :id")
    suspend fun deletePhotoById(id: Long)

    @Query("DELETE FROM gps_photos WHERE id IN (:ids)")
    suspend fun deletePhotosByIds(ids: List<Long>)
}
