package com.example.ads

import com.example.BuildConfig

/**
 * Centralized Google AdMob configuration for GPS GeoShot.
 *
 * IMPORTANT BEFORE GOOGLE PLAY STORE RELEASE:
 * 1. Replace the placeholder values inside [ProductionAdUnits] with your real
 *    AdMob Ad Unit IDs from https://admob.google.com.
 * 2. Update `admob_app_id` in `app/src/main/res/values/strings.xml` with your real
 *    AdMob App ID (currently set to Google's official test App ID).
 * 3. Switch [ACTIVE_ENVIRONMENT] from [AdEnvironment.TEST] to [AdEnvironment.PRODUCTION]
 *    only when building your signed Play Store release.
 *
 * NOTE: Debug builds (`BuildConfig.DEBUG`) and devices marked as Test Devices
 * ALWAYS force official Google test ad units automatically to prevent invalid traffic.
 */
object AdMobConfig {

    enum class AdEnvironment {
        TEST,
        PRODUCTION,
    }

    /**
     * Master release switch.
     * Keep set to [AdEnvironment.TEST] during development and pre-launch testing.
     * Change to [AdEnvironment.PRODUCTION] only after inserting real IDs in [ProductionAdUnits]
     * and updating `admob_app_id` in `strings.xml`.
     */
    val ACTIVE_ENVIRONMENT: AdEnvironment = AdEnvironment.PRODUCTION

    /**
     * Official Google AdMob Test App ID & Test Ad Unit IDs.
     * Safe for development, emulators, QA builds, and Play Console internal testing.
     * Reference: https://developers.google.com/admob/android/test-ads
     */
    object TestAdUnits {
        const val APP_ID = "ca-app-pub-3940256099942544~3347511713"
        const val BANNER = "ca-app-pub-3940256099942544/9214589741"
        const val INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
        const val REWARDED = "ca-app-pub-3940256099942544/5224354917"
        const val NATIVE = "ca-app-pub-3940256099942544/2247696110"
        const val APP_OPEN = "ca-app-pub-3940256099942544/9257395921"
    }

    /**
     * Production AdMob Ad Unit IDs — single source of truth for release launch.
     * Replace every `REPLACE_WITH_PROD_*` value with your real AdMob Ad Unit IDs before publishing.
     * Never hardcode production ad unit IDs in UI screens or other files.
     */
    object ProductionAdUnits {
        const val APP_ID = "ca-app-pub-5760431981563920~8367000516"
        const val BANNER = "ca-app-pub-5760431981563920/6903670212"
        const val INTERSTITIAL = "ca-app-pub-5760431981563920/7378312933"
        const val REWARDED = "ca-app-pub-5760431981563920/6628171141"
        const val NATIVE = "ca-app-pub-5760431981563920/6628171141"
        const val APP_OPEN = "REPLACE_WITH_PROD_APP_OPEN_UNIT_ID"
    }

    enum class AdFormat {
        BANNER,
        INTERSTITIAL,
        REWARDED,
        NATIVE,
        APP_OPEN,
    }

    /**
     * Public privacy policy URL is configured via `R.string.privacy_policy_url` in `strings.xml`
     * (leave blank until your hosted `docs/privacy-policy.html` URL is live).
     */

    /**
     * Resolves the safe ad unit ID for the requested [format].
     * Automatically falls back to official Google Test IDs when:
     * - Build is a debug build ([BuildConfig.DEBUG])
     * - [ACTIVE_ENVIRONMENT] is [AdEnvironment.TEST]
     * - Device is marked as a test device ([isTestDevice])
     * - Production ad unit ID has not been configured yet
     */
    fun resolveAdUnitId(
        format: AdFormat,
        isTestDevice: Boolean = false,
        environment: AdEnvironment = ACTIVE_ENVIRONMENT,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
    ): String {
        val forceTest = isDebugBuild || environment == AdEnvironment.TEST || isTestDevice
        val testId = when (format) {
            AdFormat.BANNER -> TestAdUnits.BANNER
            AdFormat.INTERSTITIAL -> TestAdUnits.INTERSTITIAL
            AdFormat.REWARDED -> TestAdUnits.REWARDED
            AdFormat.NATIVE -> TestAdUnits.NATIVE
            AdFormat.APP_OPEN -> TestAdUnits.APP_OPEN
        }
        if (forceTest) return testId

        val prodId = when (format) {
            AdFormat.BANNER -> ProductionAdUnits.BANNER
            AdFormat.INTERSTITIAL -> ProductionAdUnits.INTERSTITIAL
            AdFormat.REWARDED -> ProductionAdUnits.REWARDED
            AdFormat.NATIVE -> ProductionAdUnits.NATIVE
            AdFormat.APP_OPEN -> ProductionAdUnits.APP_OPEN
        }

        return if (isFormatConfiguredForProduction(format)) prodId else testId
    }

    /**
     * Returns true when [format] has a valid, non-placeholder, non-conflicting production Ad Unit ID.
     * Prevents production release builds from leaking Google test IDs or sending a Rewarded ID to a Native loader.
     */
    fun isFormatConfiguredForProduction(format: AdFormat): Boolean {
        val prodId = when (format) {
            AdFormat.BANNER -> ProductionAdUnits.BANNER
            AdFormat.INTERSTITIAL -> ProductionAdUnits.INTERSTITIAL
            AdFormat.REWARDED -> ProductionAdUnits.REWARDED
            AdFormat.NATIVE -> ProductionAdUnits.NATIVE
            AdFormat.APP_OPEN -> ProductionAdUnits.APP_OPEN
        }
        if (!isValidAdUnitId(prodId)) return false
        // Guard against reusing the exact same unit ID across incompatible formats (e.g., Rewarded vs Native)
        if (format == AdFormat.NATIVE && prodId.trim() == ProductionAdUnits.REWARDED.trim()) {
            return false
        }
        return true
    }

    /**
     * Returns true when [format] is safe to request in the active runtime environment.
     * In Debug/Test Mode, all 5 formats remain enabled using official Google test unit IDs.
     * In Production release builds, only formats with valid distinct production IDs are requested.
     */
    fun isFormatEligibleToLoad(
        format: AdFormat,
        isTestDevice: Boolean = false,
        environment: AdEnvironment = ACTIVE_ENVIRONMENT,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
    ): Boolean {
        val usingTest = isDebugBuild || environment == AdEnvironment.TEST || isTestDevice
        return usingTest || isFormatConfiguredForProduction(format)
    }

    fun isUsingTestAds(
        isTestDevice: Boolean,
        environment: AdEnvironment = ACTIVE_ENVIRONMENT,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
    ): Boolean {
        if (isDebugBuild || environment == AdEnvironment.TEST || isTestDevice) return true
        return !isValidAdUnitId(ProductionAdUnits.BANNER)
    }

    internal fun isValidAdUnitId(unitId: String): Boolean {
        val trimmed = unitId.trim()
        return trimmed.startsWith("ca-app-pub-") &&
            trimmed.contains("/") &&
            !trimmed.contains("REPLACE_WITH")
    }
}
