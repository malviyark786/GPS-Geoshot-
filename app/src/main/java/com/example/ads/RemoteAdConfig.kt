package com.example.ads

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BannerPlacement {
    HOME,
    GALLERY,
    STAMP_STUDIO,
    PHOTO_DETAIL,
}

/**
 * Remote-ready advertising and maintenance configuration model.
 *
 * Designed so future releases can bind this directly to Firebase Remote Config
 * or a public non-sensitive Firestore config document without exposing any
 * private AdMob credentials or API secrets in the client app.
 */
data class RemoteAdConfig(
    val adsMasterEnabled: Boolean = true,
    val bannerEnabled: Boolean = true,
    val bannerOnHome: Boolean = false,
    val bannerOnGallery: Boolean = true,
    val bannerOnStampStudio: Boolean = true,
    val bannerOnPhotoDetail: Boolean = false,
    val interstitialEnabled: Boolean = true,
    val interstitialCapturesInterval: Int = 8,
    val interstitialExportsInterval: Int = 5,
    val interstitialMinCooldownMs: Long = 300_000L, // 5 minutes
    val rewardedEnabled: Boolean = true,
    val nativeEnabled: Boolean = true,
    val appOpenEnabled: Boolean = true,
    val appOpenMinCooldownMs: Long = 6L * 60L * 60L * 1000L, // 6 hours
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val configVersion: Int = 2,
) {
    fun isBannerAllowed(placement: BannerPlacement): Boolean {
        if (!adsMasterEnabled || maintenanceMode || !bannerEnabled) return false
        return when (placement) {
            BannerPlacement.HOME -> bannerOnHome
            BannerPlacement.GALLERY -> bannerOnGallery
            BannerPlacement.STAMP_STUDIO -> bannerOnStampStudio
            BannerPlacement.PHOTO_DETAIL -> bannerOnPhotoDetail
        }
    }
}

/**
 * Pluggable remote config provider interface for future admin control
 * (e.g., Firebase Remote Config or read-only backend JSON endpoint).
 */
interface RemoteAdConfigSource {
    suspend fun fetchLatestConfig(): RemoteAdConfig?
}

/**
 * Manages local defaults, cached admin overrides, and reactive config updates
 * for [AdManager] and UI components.
 */
object RemoteAdConfigRepository {
    private const val PREFS_NAME = "geoshot_remote_ad_config"
    private const val KEY_ADS_MASTER = "ads_master_enabled"
    private const val KEY_BANNER_ENABLED = "banner_enabled"
    private const val KEY_INTERSTITIAL_ENABLED = "interstitial_enabled"
    private const val KEY_INTERSTITIAL_CAPTURES = "interstitial_captures_interval"
    private const val KEY_INTERSTITIAL_COOLDOWN = "interstitial_min_cooldown_ms"
    private const val KEY_REWARDED_ENABLED = "rewarded_enabled"
    private const val KEY_NATIVE_ENABLED = "native_enabled"
    private const val KEY_APP_OPEN_ENABLED = "app_open_enabled"
    private const val KEY_MAINTENANCE_MODE = "maintenance_mode"
    private const val KEY_MAINTENANCE_MSG = "maintenance_message"
    private const val KEY_CONFIG_VERSION = "config_version"

    private val _config = MutableStateFlow(RemoteAdConfig())
    val config: StateFlow<RemoteAdConfig> = _config.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaults = RemoteAdConfig()
        val savedVersion = prefs.getInt(KEY_CONFIG_VERSION, 1)
        val migratedCapturesInterval = if (savedVersion < defaults.configVersion) {
            defaults.interstitialCapturesInterval
        } else {
            prefs.getInt(KEY_INTERSTITIAL_CAPTURES, defaults.interstitialCapturesInterval)
        }.coerceAtLeast(5)
        val migratedCooldownMs = if (savedVersion < defaults.configVersion) {
            defaults.interstitialMinCooldownMs
        } else {
            prefs.getLong(KEY_INTERSTITIAL_COOLDOWN, defaults.interstitialMinCooldownMs)
        }.coerceAtLeast(180_000L)

        _config.value = RemoteAdConfig(
            adsMasterEnabled = prefs.getBoolean(KEY_ADS_MASTER, defaults.adsMasterEnabled),
            bannerEnabled = prefs.getBoolean(KEY_BANNER_ENABLED, defaults.bannerEnabled),
            interstitialEnabled = prefs.getBoolean(KEY_INTERSTITIAL_ENABLED, defaults.interstitialEnabled),
            interstitialCapturesInterval = migratedCapturesInterval,
            interstitialMinCooldownMs = migratedCooldownMs,
            rewardedEnabled = prefs.getBoolean(KEY_REWARDED_ENABLED, defaults.rewardedEnabled),
            nativeEnabled = prefs.getBoolean(KEY_NATIVE_ENABLED, defaults.nativeEnabled),
            appOpenEnabled = prefs.getBoolean(KEY_APP_OPEN_ENABLED, defaults.appOpenEnabled),
            maintenanceMode = prefs.getBoolean(KEY_MAINTENANCE_MODE, defaults.maintenanceMode),
            maintenanceMessage = prefs.getString(KEY_MAINTENANCE_MSG, defaults.maintenanceMessage).orEmpty(),
            configVersion = defaults.configVersion,
        )
        if (savedVersion < defaults.configVersion) {
            prefs.edit()
                .putInt(KEY_CONFIG_VERSION, defaults.configVersion)
                .putInt(KEY_INTERSTITIAL_CAPTURES, migratedCapturesInterval)
                .putLong(KEY_INTERSTITIAL_COOLDOWN, migratedCooldownMs)
                .apply()
        }
    }

    /**
     * Applies and caches a newly fetched [RemoteAdConfig] from a future admin/remote source.
     */
    fun applyRemoteConfig(context: Context, updated: RemoteAdConfig) {
        val sanitized = updated.copy(
            interstitialCapturesInterval = updated.interstitialCapturesInterval.coerceAtLeast(5),
            interstitialExportsInterval = updated.interstitialExportsInterval.coerceAtLeast(3),
            interstitialMinCooldownMs = updated.interstitialMinCooldownMs.coerceAtLeast(180_000L),
            appOpenMinCooldownMs = updated.appOpenMinCooldownMs.coerceAtLeast(300_000L),
        )
        _config.value = sanitized
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(KEY_CONFIG_VERSION, sanitized.configVersion)
            .putBoolean(KEY_ADS_MASTER, sanitized.adsMasterEnabled)
            .putBoolean(KEY_BANNER_ENABLED, sanitized.bannerEnabled)
            .putBoolean(KEY_INTERSTITIAL_ENABLED, sanitized.interstitialEnabled)
            .putInt(KEY_INTERSTITIAL_CAPTURES, sanitized.interstitialCapturesInterval)
            .putLong(KEY_INTERSTITIAL_COOLDOWN, sanitized.interstitialMinCooldownMs)
            .putBoolean(KEY_REWARDED_ENABLED, sanitized.rewardedEnabled)
            .putBoolean(KEY_NATIVE_ENABLED, sanitized.nativeEnabled)
            .putBoolean(KEY_APP_OPEN_ENABLED, sanitized.appOpenEnabled)
            .putBoolean(KEY_MAINTENANCE_MODE, sanitized.maintenanceMode)
            .putString(KEY_MAINTENANCE_MSG, sanitized.maintenanceMessage)
            .apply()
    }

    /**
     * Hook for future Remote Config / backend sync. Never blocks app startup.
     */
    suspend fun refreshFromSource(context: Context, source: RemoteAdConfigSource) {
        runCatching { source.fetchLatestConfig() }
            .getOrNull()
            ?.let { applyRemoteConfig(context, it) }
    }
}
