package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.stampPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "geolens_stamp_prefs",
)

class StampPreferencesRepository(private val context: Context) {

    private object Keys {
        val STYLE = stringPreferencesKey("stamp_style")
        val COORD_FORMAT = stringPreferencesKey("coord_format")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val SHOW_COORDS = booleanPreferencesKey("show_coords")
        val SHOW_ADDRESS = booleanPreferencesKey("show_address")
        val SHOW_ALTITUDE = booleanPreferencesKey("show_altitude")
        val SHOW_COMPASS = booleanPreferencesKey("show_compass")
        val SHOW_ACCURACY = booleanPreferencesKey("show_accuracy")
        val SHOW_TIMESTAMP = booleanPreferencesKey("show_timestamp")
        val TIMESTAMP_FORMAT = stringPreferencesKey("timestamp_format")
        val SHOW_REVENUE_DETAILS = booleanPreferencesKey("show_revenue_details")
        val SHOW_CUSTOM_TAG = booleanPreferencesKey("show_custom_tag")
        val CUSTOM_TAG = stringPreferencesKey("custom_tag")
        val CAMERA_FLASH_MODE = stringPreferencesKey("camera_flash_mode")
        val CAMERA_GRID_ENABLED = booleanPreferencesKey("camera_grid_enabled")
        val CAMERA_HORIZON_LEVEL_ENABLED = booleanPreferencesKey("camera_horizon_level_enabled")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val AUTO_PREVIEW_AFTER_CAPTURE = booleanPreferencesKey("auto_preview_after_capture")
        val GUEST_MODE_SKIPPED_SIGN_IN = booleanPreferencesKey("guest_mode_skipped_sign_in")
    }

    val stampConfig: Flow<StampConfig> = context.stampPreferencesDataStore.data.map { prefs ->
        StampConfig(
            style = prefs[Keys.STYLE]?.let { name ->
                StampStyle.entries.firstOrNull { it.name == name }
            } ?: StampStyle.FIELD_CARD,
            coordinateFormat = prefs[Keys.COORD_FORMAT]?.let { name ->
                CoordinateFormat.entries.firstOrNull { it.name == name }
            } ?: CoordinateFormat.DECIMAL,
            unitSystem = prefs[Keys.UNIT_SYSTEM]?.let { name ->
                UnitSystem.entries.firstOrNull { it.name == name }
            } ?: UnitSystem.METRIC,
            showCoordinates = prefs[Keys.SHOW_COORDS] ?: true,
            showAddress = prefs[Keys.SHOW_ADDRESS] ?: true,
            showAltitude = prefs[Keys.SHOW_ALTITUDE] ?: true,
            showCompass = prefs[Keys.SHOW_COMPASS] ?: true,
            showAccuracy = prefs[Keys.SHOW_ACCURACY] ?: true,
            showTimestamp = prefs[Keys.SHOW_TIMESTAMP] ?: true,
            timestampFormat = prefs[Keys.TIMESTAMP_FORMAT]?.let { name ->
                TimestampFormat.entries.firstOrNull { it.name == name }
            } ?: TimestampFormat.FULL_DAY_TZ,
            showRevenueDetails = prefs[Keys.SHOW_REVENUE_DETAILS] ?: true,
            showCustomTag = prefs[Keys.SHOW_CUSTOM_TAG] ?: false,
            customTag = prefs[Keys.CUSTOM_TAG] ?: "",
        )
    }

    val cameraFlashMode: Flow<CameraFlashMode> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.CAMERA_FLASH_MODE]?.let { name ->
            CameraFlashMode.entries.firstOrNull { it.name == name }
        } ?: CameraFlashMode.AUTO
    }

    val cameraGridEnabled: Flow<Boolean> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.CAMERA_GRID_ENABLED] ?: true
    }

    val cameraHorizonLevelEnabled: Flow<Boolean> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.CAMERA_HORIZON_LEVEL_ENABLED] ?: true
    }

    val hapticFeedbackEnabled: Flow<Boolean> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.HAPTIC_FEEDBACK_ENABLED] ?: true
    }

    val autoPreviewAfterCapture: Flow<Boolean> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.AUTO_PREVIEW_AFTER_CAPTURE] ?: false
    }

    val guestModeSkippedSignIn: Flow<Boolean> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.GUEST_MODE_SKIPPED_SIGN_IN] ?: false
    }

    suspend fun updateStyle(style: StampStyle) {
        context.stampPreferencesDataStore.edit { it[Keys.STYLE] = style.name }
    }

    suspend fun updateCoordinateFormat(format: CoordinateFormat) {
        context.stampPreferencesDataStore.edit { it[Keys.COORD_FORMAT] = format.name }
    }

    suspend fun updateUnitSystem(unitSystem: UnitSystem) {
        context.stampPreferencesDataStore.edit { it[Keys.UNIT_SYSTEM] = unitSystem.name }
    }

    suspend fun updateShowCoordinates(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_COORDS] = enabled }
    }

    suspend fun updateShowAddress(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_ADDRESS] = enabled }
    }

    suspend fun updateShowAltitude(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_ALTITUDE] = enabled }
    }

    suspend fun updateShowCompass(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_COMPASS] = enabled }
    }

    suspend fun updateShowAccuracy(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_ACCURACY] = enabled }
    }

    suspend fun updateShowTimestamp(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_TIMESTAMP] = enabled }
    }

    suspend fun updateTimestampFormat(format: TimestampFormat) {
        context.stampPreferencesDataStore.edit { it[Keys.TIMESTAMP_FORMAT] = format.name }
    }

    suspend fun updateShowRevenueDetails(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_REVENUE_DETAILS] = enabled }
    }

    suspend fun updateShowCustomTag(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_CUSTOM_TAG] = enabled }
    }

    suspend fun updateCustomTag(tag: String) {
        context.stampPreferencesDataStore.edit { it[Keys.CUSTOM_TAG] = tag }
    }

    suspend fun updateCameraFlashMode(mode: CameraFlashMode) {
        context.stampPreferencesDataStore.edit { it[Keys.CAMERA_FLASH_MODE] = mode.name }
    }

    suspend fun updateCameraGridEnabled(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.CAMERA_GRID_ENABLED] = enabled }
    }

    suspend fun updateCameraHorizonLevelEnabled(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.CAMERA_HORIZON_LEVEL_ENABLED] = enabled }
    }

    suspend fun updateHapticFeedbackEnabled(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.HAPTIC_FEEDBACK_ENABLED] = enabled }
    }

    suspend fun updateAutoPreviewAfterCapture(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.AUTO_PREVIEW_AFTER_CAPTURE] = enabled }
    }

    suspend fun updateGuestModeSkippedSignIn(skipped: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.GUEST_MODE_SKIPPED_SIGN_IN] = skipped }
    }

    suspend fun applyCloudStampConfig(config: StampConfig) {
        context.stampPreferencesDataStore.edit { prefs ->
            prefs[Keys.STYLE] = config.style.name
            prefs[Keys.COORD_FORMAT] = config.coordinateFormat.name
            prefs[Keys.UNIT_SYSTEM] = config.unitSystem.name
            prefs[Keys.SHOW_COORDS] = config.showCoordinates
            prefs[Keys.SHOW_ADDRESS] = config.showAddress
            prefs[Keys.SHOW_ALTITUDE] = config.showAltitude
            prefs[Keys.SHOW_COMPASS] = config.showCompass
            prefs[Keys.SHOW_ACCURACY] = config.showAccuracy
            prefs[Keys.SHOW_TIMESTAMP] = config.showTimestamp
            prefs[Keys.TIMESTAMP_FORMAT] = config.timestampFormat.name
            prefs[Keys.SHOW_REVENUE_DETAILS] = config.showRevenueDetails
            prefs[Keys.SHOW_CUSTOM_TAG] = config.showCustomTag
            prefs[Keys.CUSTOM_TAG] = config.customTag
        }
    }
}
