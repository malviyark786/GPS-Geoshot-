package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdConsentManager
import com.example.ads.AdManager
import com.example.ads.AdMobInitializer
import com.example.ads.AdMobTestDeviceHelper
import com.example.ads.BannerPlacement
import com.example.ads.GeoShotPremiumManager
import com.example.ads.RemoteAdConfigRepository
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * Responsive, lifecycle-aware Google AdMob Anchored Adaptive Banner for Jetpack Compose.
 *
 * - Waits for background MobileAds initialization & UMP consent before creating an AdView.
 * - Automatically suppresses ads for GeoShot Premium (ad-free), offline devices, or Remote Config disables.
 * - Collapses gracefully on load failure so app UI stays clean and functional.
 * - Uses clear visual separation to prevent accidental ad clicks.
 */
@Composable
fun AdBannerBar(
    modifier: Modifier = Modifier,
    placement: BannerPlacement = BannerPlacement.GALLERY,
) {
    if (LocalInspectionMode.current) return

    val adsInitialized by AdMobInitializer.isInitialized.collectAsStateWithLifecycle()
    val entitlements by GeoShotPremiumManager.entitlements.collectAsStateWithLifecycle()
    val remoteConfig by RemoteAdConfigRepository.config.collectAsStateWithLifecycle()
    val isOnline by AdManager.isOnline.collectAsStateWithLifecycle()
    val consentState by AdConsentManager.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    if (!adsInitialized ||
        entitlements.isAdFree ||
        !isOnline ||
        !consentState.canRequestAds ||
        !remoteConfig.isBannerAllowed(placement) ||
        !AdManager.isFormatEligible(context, com.example.ads.AdMobConfig.AdFormat.BANNER)
    ) {
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val adUnitId = remember(context, consentState.preferNonPersonalizedAds) {
        AdMobTestDeviceHelper.resolveBannerAdUnitId(context)
    }
    var loadFailed by remember(adUnitId, placement, isOnline) { mutableStateOf(false) }

    if (loadFailed) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("admob_banner_container"),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val adWidthDp = maxWidth.value.toInt().coerceAtLeast(320)
            val adView = remember(adWidthDp, adUnitId, consentState.preferNonPersonalizedAds) {
                runCatching {
                    AdView(context).apply {
                        this.adUnitId = adUnitId
                        setAdSize(
                            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                                context,
                                adWidthDp,
                            ),
                        )
                        adListener = object : AdListener() {
                            override fun onAdLoaded() {
                                loadFailed = false
                                AdManager.reportBannerLoadState(loaded = true)
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                loadFailed = true
                                AdManager.reportBannerLoadState(
                                    loaded = false,
                                    errorMessage = "Banner unavailable: ${error.message}",
                                )
                            }
                        }
                        loadAd(AdManager.buildAdRequest())
                    }
                }.onFailure { err ->
                    loadFailed = true
                    AdManager.reportBannerLoadState(
                        loaded = false,
                        errorMessage = "Banner skipped: ${err.message}",
                    )
                }.getOrNull()
            }

            if (adView != null) {
                DisposableEffect(lifecycleOwner, adView) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> runCatching { adView.resume() }
                            Lifecycle.Event.ON_PAUSE -> runCatching { adView.pause() }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        runCatching { adView.destroy() }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    key(adView) {
                        AndroidView(
                            factory = { adView },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
