package com.example

import com.example.ads.AdFrequencyPolicy
import com.example.ads.AdMobConfig
import com.example.ads.BannerPlacement
import com.example.ads.GeoShotEntitlements
import com.example.ads.GeoShotTier
import com.example.ads.RemoteAdConfig
import com.example.data.GpsPhotoEntity
import com.example.service.PhotoShareExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdMonetizationTest {

    @Test
    fun resolveAdUnitId_returnsAllFiveOfficialGoogleTestIdsInTestMode() {
        assertEquals(
            AdMobConfig.TestAdUnits.BANNER,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.BANNER,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.TEST,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.TestAdUnits.INTERSTITIAL,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.INTERSTITIAL,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.TEST,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.TestAdUnits.REWARDED,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.REWARDED,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.TEST,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.TestAdUnits.NATIVE,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.NATIVE,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.TEST,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.TestAdUnits.APP_OPEN,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.APP_OPEN,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.TEST,
                isDebugBuild = false,
            ),
        )
    }

    @Test
    fun resolveAdUnitId_usesConfiguredProductionIdsAndGuardsUnconfiguredOrConflictingFormats() {
        // Configured distinct production formats resolve to real production IDs in release builds
        assertEquals(
            AdMobConfig.ProductionAdUnits.BANNER,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.BANNER,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.ProductionAdUnits.INTERSTITIAL,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.INTERSTITIAL,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        assertEquals(
            AdMobConfig.ProductionAdUnits.REWARDED,
            AdMobConfig.resolveAdUnitId(
                format = AdMobConfig.AdFormat.REWARDED,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        assertTrue(
            AdMobConfig.isFormatEligibleToLoad(
                format = AdMobConfig.AdFormat.BANNER,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        // Unconfigured App Open placeholder & Rewarded-duplicated Native ID are safely paused in production release
        assertFalse(
            AdMobConfig.isFormatEligibleToLoad(
                format = AdMobConfig.AdFormat.APP_OPEN,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        assertFalse(
            AdMobConfig.isFormatEligibleToLoad(
                format = AdMobConfig.AdFormat.NATIVE,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = false,
            ),
        )
        // Debug builds always allow all 5 formats using official Google test IDs
        for (format in AdMobConfig.AdFormat.entries) {
            assertTrue(
                AdMobConfig.isFormatEligibleToLoad(
                    format = format,
                    isTestDevice = false,
                    environment = AdMobConfig.AdEnvironment.PRODUCTION,
                    isDebugBuild = true,
                ),
            )
            val debugId = AdMobConfig.resolveAdUnitId(
                format = format,
                isTestDevice = false,
                environment = AdMobConfig.AdEnvironment.PRODUCTION,
                isDebugBuild = true,
            )
            assertTrue("Expected test prefix in debug for $format, got $debugId", debugId.startsWith("ca-app-pub-3940256099942544/"))
        }
    }

    @Test
    fun interstitialFrequencyPolicy_neverShowsOnEveryPhotoAndBlocksCameraAndAdFree() {
        val now = 1_000_000L
        // First capture should never trigger interstitial
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 1,
                cadence = 3,
                lastShownAtMs = 0L,
                minCooldownMs = 90_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // 3rd completion outside camera session is eligible
        assertTrue(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 3,
                cadence = 3,
                lastShownAtMs = 0L,
                minCooldownMs = 90_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked when camera session is active
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 3,
                cadence = 3,
                lastShownAtMs = 0L,
                minCooldownMs = 90_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = true,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked during cooldown
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 6,
                cadence = 3,
                lastShownAtMs = now - 30_000L,
                minCooldownMs = 90_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked for GeoShot Premium (ad-free)
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 3,
                cadence = 3,
                lastShownAtMs = 0L,
                minCooldownMs = 90_000L,
                nowMs = now,
                isAdFree = true,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked during initial launch grace period
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 8,
                cadence = 8,
                lastShownAtMs = 0L,
                minCooldownMs = 300_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
                sessionStartedAtMs = now - 30_000L,
                launchGracePeriodMs = AdFrequencyPolicy.LAUNCH_GRACE_PERIOD_MS,
            ),
        )
        // Blocked once per-session interstitial cap is reached
        assertFalse(
            AdFrequencyPolicy.shouldShowInterstitial(
                completedCount = 16,
                cadence = 8,
                lastShownAtMs = 0L,
                minCooldownMs = 300_000L,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
                sessionShownCount = AdFrequencyPolicy.MAX_INTERSTITIALS_PER_SESSION,
            ),
        )
    }

    @Test
    fun appOpenPolicy_blocksColdLaunchCameraSessionAndExpiredAds() {
        val now = 20_000_000L
        val fiveHoursMs = 5L * 60L * 60L * 1000L
        val sixHoursMs = 6L * 60L * 60L * 1000L

        // Blocked on initial launch before backgrounding
        assertFalse(
            AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = false,
                loadedAtMs = now - 60_000L,
                lastShownAtMs = 0L,
                minCooldownMs = sixHoursMs,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked when camera session is active
        assertFalse(
            AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = true,
                loadedAtMs = now - 60_000L,
                lastShownAtMs = 0L,
                minCooldownMs = sixHoursMs,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = true,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Blocked when returning from a brief app switch (e.g. sharing photo or opening Maps)
        assertFalse(
            AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = true,
                loadedAtMs = now - 60_000L,
                lastShownAtMs = 0L,
                minCooldownMs = sixHoursMs,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
                lastBackgroundedAtMs = now - 15_000L,
                minBackgroundDurationMs = AdFrequencyPolicy.MIN_BACKGROUND_DURATION_FOR_APP_OPEN_MS,
            ),
        )
        // Blocked when loaded ad is older than 4 hours
        assertFalse(
            AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = true,
                loadedAtMs = now - fiveHoursMs,
                lastShownAtMs = 0L,
                minCooldownMs = sixHoursMs,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
            ),
        )
        // Allowed on eligible foreground resume outside camera after real background absence
        assertTrue(
            AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = true,
                loadedAtMs = now - 60_000L,
                lastShownAtMs = 0L,
                minCooldownMs = sixHoursMs,
                nowMs = now,
                isAdFree = false,
                isFormatEnabled = true,
                isCameraSessionActive = false,
                isAnotherFullScreenAdShowing = false,
                lastBackgroundedAtMs = now - 120_000L,
                minBackgroundDurationMs = AdFrequencyPolicy.MIN_BACKGROUND_DURATION_FOR_APP_OPEN_MS,
            ),
        )
    }

    @Test
    fun remoteAdConfig_respectsMaintenanceModeAndPerPlacementFlags() {
        val normal = RemoteAdConfig()
        assertFalse(normal.isBannerAllowed(BannerPlacement.HOME))
        assertFalse(normal.isBannerAllowed(BannerPlacement.PHOTO_DETAIL))
        assertTrue(normal.isBannerAllowed(BannerPlacement.GALLERY))
        assertTrue(normal.isBannerAllowed(BannerPlacement.STAMP_STUDIO))
        assertEquals(8, normal.interstitialCapturesInterval)
        assertEquals(5, normal.interstitialExportsInterval)
        assertEquals(300_000L, normal.interstitialMinCooldownMs)

        val maintenance = normal.copy(maintenanceMode = true)
        assertFalse(maintenance.isBannerAllowed(BannerPlacement.GALLERY))
        assertFalse(maintenance.isBannerAllowed(BannerPlacement.STAMP_STUDIO))

        val galleryDisabled = normal.copy(bannerOnGallery = false)
        assertFalse(galleryDisabled.isBannerAllowed(BannerPlacement.GALLERY))
        assertTrue(galleryDisabled.isBannerAllowed(BannerPlacement.STAMP_STUDIO))
    }

    @Test
    fun entitlements_handleFreeRewardedAndFuturePremiumProperly() {
        val now = 5_000_000L
        val free = GeoShotEntitlements()
        assertFalse(free.isAdFree)
        assertFalse(free.hasPremiumTemplateAccess(now))
        assertFalse(free.hasBonusExportAccess(now))

        val rewardedUnlocked = free.copy(
            premiumTemplatesUnlockedUntilMs = now + 1000L,
            bonusExportPassUntilMs = now + 1000L,
        )
        assertFalse(rewardedUnlocked.isAdFree)
        assertTrue(rewardedUnlocked.hasPremiumTemplateAccess(now))
        assertTrue(rewardedUnlocked.hasBonusExportAccess(now))

        val premium = GeoShotEntitlements(tier = GeoShotTier.PREMIUM_YEARLY)
        assertTrue(premium.isAdFree)
        assertTrue(premium.hasPremiumTemplateAccess(now))
        assertTrue(premium.hasBonusExportAccess(now))
    }

    @Test
    fun verificationReportBuilder_includesKeyGeoTelemetry() {
        val sample = GpsPhotoEntity(
            id = 42L,
            mediaUri = "content://media/external/images/media/42",
            displayName = "GPSGeoShot_20261211.jpg",
            capturedAtMillis = 1_765_460_000_000L,
            latitude = 12.971599,
            longitude = 77.594563,
            altitudeMeters = 918.4,
            accuracyMeters = 4.5f,
            headingDegrees = 180f,
            addressLine = "MG Road",
            localityLine = "Bengaluru, Karnataka",
            stampStyle = "FIELD_CARD",
            note = "Boundary pillar verified",
        )
        val report = PhotoShareExportHelper.buildVerificationReportText(sample)
        assertTrue(report.contains("GPS VERIFICATION REPORT"))
        assertTrue(report.contains("12.971599"))
        assertTrue(report.contains("MG Road"))
        assertTrue(report.contains("Boundary pillar verified"))
    }
}
