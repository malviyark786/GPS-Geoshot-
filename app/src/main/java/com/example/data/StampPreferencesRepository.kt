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
        val SHOW_SURVEY_NUMBER = booleanPreferencesKey("show_survey_number")
        val AUTO_FETCH_SURVEY_NUMBER = booleanPreferencesKey("auto_fetch_survey_number")
        val SURVEY_NUMBER = stringPreferencesKey("survey_number")
        val SURVEY_SUB_DIVISION = stringPreferencesKey("survey_sub_division")
        val SURVEY_VILLAGE_OVERRIDE = stringPreferencesKey("survey_village_override")
        val SURVEY_SEARCH_RADIUS = stringPreferencesKey("survey_search_radius")
        val INCLUDE_PLOT_REF_FALLBACK = booleanPreferencesKey("include_plot_ref_fallback")
        val SHOW_REVENUE_DETAILS = booleanPreferencesKey("show_revenue_details")
        val CUSTOM_GIS_ENDPOINT = stringPreferencesKey("custom_gis_endpoint")
        val SHOW_CUSTOM_TAG = booleanPreferencesKey("show_custom_tag")
        val CUSTOM_TAG = stringPreferencesKey("custom_tag")
        val CAMERA_FLASH_MODE = stringPreferencesKey("camera_flash_mode")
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
            showSurveyNumber = prefs[Keys.SHOW_SURVEY_NUMBER] ?: true,
            autoFetchSurveyNumber = prefs[Keys.AUTO_FETCH_SURVEY_NUMBER] ?: true,
            surveyNumber = prefs[Keys.SURVEY_NUMBER] ?: "",
            surveySubDivision = prefs[Keys.SURVEY_SUB_DIVISION] ?: "",
            surveyVillageOverride = prefs[Keys.SURVEY_VILLAGE_OVERRIDE] ?: "",
            surveySearchRadius = prefs[Keys.SURVEY_SEARCH_RADIUS]?.let { name ->
                SurveySearchRadius.entries.firstOrNull { it.name == name }
            } ?: SurveySearchRadius.MEDIUM,
            includePlotRefFallback = prefs[Keys.INCLUDE_PLOT_REF_FALLBACK] ?: true,
            showRevenueDetails = prefs[Keys.SHOW_REVENUE_DETAILS] ?: true,
            customGisEndpoint = prefs[Keys.CUSTOM_GIS_ENDPOINT] ?: "",
            showCustomTag = prefs[Keys.SHOW_CUSTOM_TAG] ?: false,
            customTag = prefs[Keys.CUSTOM_TAG] ?: "",
        )
    }

    val cameraFlashMode: Flow<CameraFlashMode> = context.stampPreferencesDataStore.data.map { prefs ->
        prefs[Keys.CAMERA_FLASH_MODE]?.let { name ->
            CameraFlashMode.entries.firstOrNull { it.name == name }
        } ?: CameraFlashMode.AUTO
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

    suspend fun updateShowSurveyNumber(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_SURVEY_NUMBER] = enabled }
    }

    suspend fun updateAutoFetchSurveyNumber(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.AUTO_FETCH_SURVEY_NUMBER] = enabled }
    }

    suspend fun updateSurveyNumber(surveyNumber: String) {
        context.stampPreferencesDataStore.edit { it[Keys.SURVEY_NUMBER] = surveyNumber }
    }

    suspend fun updateSurveySubDivision(subDivision: String) {
        context.stampPreferencesDataStore.edit { it[Keys.SURVEY_SUB_DIVISION] = subDivision }
    }

    suspend fun updateSurveyVillageOverride(village: String) {
        context.stampPreferencesDataStore.edit { it[Keys.SURVEY_VILLAGE_OVERRIDE] = village }
    }

    suspend fun updateSurveySearchRadius(radius: SurveySearchRadius) {
        context.stampPreferencesDataStore.edit { it[Keys.SURVEY_SEARCH_RADIUS] = radius.name }
    }

    suspend fun updateIncludePlotRefFallback(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.INCLUDE_PLOT_REF_FALLBACK] = enabled }
    }

    suspend fun updateShowRevenueDetails(enabled: Boolean) {
        context.stampPreferencesDataStore.edit { it[Keys.SHOW_REVENUE_DETAILS] = enabled }
    }

    suspend fun updateCustomGisEndpoint(endpoint: String) {
        context.stampPreferencesDataStore.edit { it[Keys.CUSTOM_GIS_ENDPOINT] = endpoint }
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
}
