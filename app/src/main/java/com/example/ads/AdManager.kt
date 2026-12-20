package com.example.ads

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.VideoOptions
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class AdFormatLoadState {
    IDLE,
    LOADING,
    READY,
    FAILED,
    DISABLED,
    OFFLINE,
}

data class AdManagerSnapshot(
    val sdkInitialized: Boolean = false,
    val isOnline: Boolean = true,
    val isTestMode: Boolean = true,
    val bannerState: AdFormatLoadState = AdFormatLoadState.IDLE,
    val interstitialState: AdFormatLoadState = AdFormatLoadState.IDLE,
    val rewardedState: AdFormatLoadState = AdFormatLoadState.IDLE,
    val nativeState: AdFormatLoadState = AdFormatLoadState.IDLE,
    val appOpenState: AdFormatLoadState = AdFormatLoadState.IDLE,
    val lastDiagnosticMessage: String = "Ready",
)

/**
 * Pure, unit-testable frequency capping and eligibility rules for all ad formats.
 */
object AdFrequencyPolicy {
    private const val APP_OPEN_EXPIRY_MS = 4L * 60L * 60L * 1000L // Google's 4-hour expiry rule
    const val MAX_INTERSTITIALS_PER_SESSION = 2
    const val LAUNCH_GRACE_PERIOD_MS = 120_000L // 2 minutes without surprise full-screen ads after launch
    const val MIN_BACKGROUND_DURATION_FOR_APP_OPEN_MS = 60_000L // Avoid showing App Open on brief share/Maps switches

    fun shouldShowInterstitial(
        completedCount: Int,
        cadence: Int,
        lastShownAtMs: Long,
        minCooldownMs: Long,
        nowMs: Long,
        isAdFree: Boolean,
        isFormatEnabled: Boolean,
        isCameraSessionActive: Boolean,
        isAnotherFullScreenAdShowing: Boolean,
        sessionShownCount: Int = 0,
        maxPerSession: Int = MAX_INTERSTITIALS_PER_SESSION,
        sessionStartedAtMs: Long = 0L,
        launchGracePeriodMs: Long = 0L,
    ): Boolean {
        if (isAdFree || !isFormatEnabled || isCameraSessionActive || isAnotherFullScreenAdShowing) {
            return false
        }
        if (sessionShownCount >= maxPerSession) return false
        if (sessionStartedAtMs > 0L && launchGracePeriodMs > 0L &&
            (nowMs - sessionStartedAtMs) < launchGracePeriodMs
        ) {
            return false
        }
        val safeCadence = cadence.coerceAtLeast(2)
        if (completedCount <= 0 || completedCount % safeCadence != 0) return false
        if (lastShownAtMs > 0L && (nowMs - lastShownAtMs) < minCooldownMs) return false
        return true
    }

    fun shouldShowAppOpen(
        hasBeenBackgroundedOnce: Boolean,
        loadedAtMs: Long,
        lastShownAtMs: Long,
        minCooldownMs: Long,
        nowMs: Long,
        isAdFree: Boolean,
        isFormatEnabled: Boolean,
        isCameraSessionActive: Boolean,
        isAnotherFullScreenAdShowing: Boolean,
        lastBackgroundedAtMs: Long = 0L,
        minBackgroundDurationMs: Long = 0L,
    ): Boolean {
        if (!hasBeenBackgroundedOnce) return false
        if (isAdFree || !isFormatEnabled || isCameraSessionActive || isAnotherFullScreenAdShowing) {
            return false
        }
        if (lastBackgroundedAtMs > 0L && minBackgroundDurationMs > 0L &&
            (nowMs - lastBackgroundedAtMs) < minBackgroundDurationMs
        ) {
            return false
        }
        if (loadedAtMs <= 0L || (nowMs - loadedAtMs) >= APP_OPEN_EXPIRY_MS) return false
        if (lastShownAtMs > 0L && (nowMs - lastShownAtMs) < minCooldownMs) return false
        return true
    }

    fun computeRetryBackoffMs(attemptIndex: Int): Long {
        val clamped = attemptIndex.coerceIn(0, 3)
        return when (clamped) {
            0 -> 15_000L
            1 -> 30_000L
            2 -> 60_000L
            else -> 120_000L
        }
    }
}

/**
 * Manages AdMob test device registration and delegates all unit ID resolution
 * to the single centralized [AdMobConfig].
 */
object AdMobTestDeviceHelper {
    private const val PREFS_NAME = "geoshot_admob_test_prefs"
    private const val KEY_THIS_DEVICE_TEST = "this_device_is_test"

    @Volatile
    private var cachedDeviceTestId: String? = null

    @Volatile
    private var cachedDeviceTestIdLoaded: Boolean = false

    @Volatile
    private var cachedThisDeviceTest: Boolean? = null

    @SuppressLint("HardwareIds")
    fun computeDeviceTestId(context: Context): String? {
        if (cachedDeviceTestIdLoaded) return cachedDeviceTestId
        val androidId = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ANDROID_ID,
            )
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val computed = if (androidId != null) {
            runCatching {
                val digest = MessageDigest.getInstance("MD5").digest(androidId.toByteArray())
                digest.joinToString("") { "%02X".format(Locale.US, it) }
            }.getOrNull()
        } else {
            null
        }
        cachedDeviceTestId = computed
        cachedDeviceTestIdLoaded = true
        return computed
    }

    fun isThisDeviceMarkedAsTest(context: Context): Boolean {
        cachedThisDeviceTest?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // Default to true in debug builds or while AdMobConfig is in TEST environment
        val defaultTest = BuildConfig.DEBUG || AdMobConfig.ACTIVE_ENVIRONMENT == AdMobConfig.AdEnvironment.TEST
        val value = prefs.getBoolean(KEY_THIS_DEVICE_TEST, defaultTest)
        cachedThisDeviceTest = value
        return value
    }

    fun setThisDeviceMarkedAsTest(context: Context, enabled: Boolean) {
        cachedThisDeviceTest = enabled
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_THIS_DEVICE_TEST, enabled).apply()
        if (AdMobInitializer.isInitialized.value) {
            applyTestDeviceConfiguration(context)
        }
        AdManager.refreshTestModeSnapshot(context)
    }

    fun getConfiguredTestDeviceIds(context: Context): List<String> {
        val raw = runCatching { context.getString(R.string.admob_test_device_ids) }.getOrDefault("")
        val configured = raw.split(",")
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() }

        return buildSet {
            add(AdRequest.DEVICE_ID_EMULATOR)
            addAll(configured)
            if (BuildConfig.DEBUG || isThisDeviceMarkedAsTest(context)) {
                computeDeviceTestId(context)?.let { add(it) }
            }
        }.toList()
    }

    fun isCurrentDeviceProtectedAsTest(context: Context): Boolean {
        if (BuildConfig.DEBUG || AdMobConfig.ACTIVE_ENVIRONMENT == AdMobConfig.AdEnvironment.TEST) {
            return true
        }
        if (isThisDeviceMarkedAsTest(context)) return true
        val currentHash = computeDeviceTestId(context) ?: return false
        val configured = runCatching { context.getString(R.string.admob_test_device_ids) }
            .getOrDefault("")
            .split(",")
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() }
        return configured.contains(currentHash)
    }

    fun applyTestDeviceConfiguration(context: Context) {
        runCatching {
            val testIds = getConfiguredTestDeviceIds(context)
            val config = RequestConfiguration.Builder()
                .setTestDeviceIds(testIds)
                .build()
            MobileAds.setRequestConfiguration(config)
            Log.d("GeoShotAds", "AdMob test devices configured (${testIds.size} entries)")
        }
    }

    fun resolveAdUnitId(context: Context, format: AdMobConfig.AdFormat): String =
        AdMobConfig.resolveAdUnitId(
            format = format,
            isTestDevice = isCurrentDeviceProtectedAsTest(context),
        )

    fun resolveBannerAdUnitId(context: Context): String =
        resolveAdUnitId(context, AdMobConfig.AdFormat.BANNER)

    fun resolveInterstitialAdUnitId(context: Context): String =
        resolveAdUnitId(context, AdMobConfig.AdFormat.INTERSTITIAL)

    fun resolveRewardedAdUnitId(context: Context): String =
        resolveAdUnitId(context, AdMobConfig.AdFormat.REWARDED)

    fun resolveNativeAdUnitId(context: Context): String =
        resolveAdUnitId(context, AdMobConfig.AdFormat.NATIVE)

    fun resolveAppOpenAdUnitId(context: Context): String =
        resolveAdUnitId(context, AdMobConfig.AdFormat.APP_OPEN)
}

/**
 * Background-safe MobileAds initializer. Never blocks camera or GPS startup.
 */
object AdMobInitializer {
    private val started = AtomicBoolean(false)
    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    fun initialize(context: Context, onReady: () -> Unit = {}) {
        val appContext = context.applicationContext
        if (_isInitialized.value) {
            onReady()
            return
        }
        if (started.compareAndSet(false, true)) {
            runCatching {
                AdMobTestDeviceHelper.applyTestDeviceConfiguration(appContext)
                MobileAds.initialize(appContext) {
                    _isInitialized.value = true
                    Log.d("GeoShotAds", "Google Mobile Ads SDK initialized")
                    onReady()
                }
            }.onFailure { err ->
                started.set(false)
                Log.w("GeoShotAds", "MobileAds initialization skipped: ${err.message}")
            }
        }
    }
}

/**
 * Centralized Smart AdManager for GPS GeoShot.
 *
 * Coordinates all five Google AdMob formats:
 * 1. Banner Ads (via [buildAdRequest] + [canDisplayBanner])
 * 2. Interstitial Ads (frequency-capped after completed workflows, never during capture)
 * 3. Rewarded Video Ads (voluntary opt-in with verified completion reward)
 * 4. Native Ads (lifecycle-managed single cache for gallery/history screens)
 * 5. App Open Ads (foreground-resume only, strictly blocked on camera screens)
 *
 * Handles connectivity, exponential backoff retries, duplicate prevention,
 * UMP consent, RemoteAdConfig toggles, and GeoShot Premium ad-free entitlements.
 */
object AdManager : Application.ActivityLifecycleCallbacks {
    private const val TAG = "GeoShotAdManager"
    private const val MAX_RETRY_ATTEMPTS = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var appContext: Context? = null
    private val initialized = AtomicBoolean(false)
    private val lifecycleRegistered = AtomicBoolean(false)
    private val isShowingFullScreenAd = AtomicBoolean(false)

    private val _snapshot = MutableStateFlow(AdManagerSnapshot())
    val snapshot: StateFlow<AdManagerSnapshot> = _snapshot.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    // Interstitial state
    private var interstitialAd: InterstitialAd? = null
    private var isLoadingInterstitial = false
    private var interstitialRetryAttempt = 0
    private var interstitialRetryJob: Job? = null
    private var completedSaveCounter = 0
    private var hasPendingSavesForTransition = false
    private var completedExportCounter = 0
    private var lastInterstitialShownAtMs = 0L
    private var sessionInterstitialsShown = 0
    private val sessionStartedAtMs = System.currentTimeMillis()

    // Rewarded Video state
    private var rewardedAd: RewardedAd? = null
    private var isLoadingRewarded = false
    private var rewardedRetryAttempt = 0
    private var rewardedRetryJob: Job? = null

    // Native Ad state (single managed instance prevents duplicate scroll requests & memory leaks)
    private val _nativeAd = MutableStateFlow<NativeAd?>(null)
    val nativeAd: StateFlow<NativeAd?> = _nativeAd.asStateFlow()
    private var isLoadingNative = false
    private var nativeRetryAttempt = 0
    private var nativeRetryJob: Job? = null

    // App Open Ad state
    private var appOpenAd: AppOpenAd? = null
    private var appOpenLoadedAtMs = 0L
    private var isLoadingAppOpen = false
    private var appOpenRetryAttempt = 0
    private var appOpenRetryJob: Job? = null
    private var lastAppOpenShownAtMs = 0L
    private var preloadJob: Job? = null

    // App foreground/background + route tracking
    private var startedActivityCount = 0
    private var isChangingConfigurations = false
    private var hasBeenBackgroundedOnce = false
    private var lastBackgroundedAtMs = 0L
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var isCameraSessionActive: Boolean = true // Default true until UI reports non-camera route

    @Volatile
    private var isCaptureOrEditBusy: Boolean = false

    fun attachApplication(application: Application) {
        val ctx = application.applicationContext
        appContext = ctx
        RemoteAdConfigRepository.initialize(ctx)
        GeoShotPremiumManager.initialize(ctx)
        AdConsentManager.initializePreferences(ctx)

        if (lifecycleRegistered.compareAndSet(false, true)) {
            application.registerActivityLifecycleCallbacks(this)
            registerConnectivityMonitor(ctx)
        }
        refreshTestModeSnapshot(ctx)
    }

    /**
     * Starts non-blocking UMP consent check + background MobileAds SDK initialization.
     * Delayed slightly so camera preview & GPS location lock get top startup priority.
     */
    fun initializeForActivity(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val ctx = activity.applicationContext
        if (appContext == null) {
            appContext = ctx
            RemoteAdConfigRepository.initialize(ctx)
            GeoShotPremiumManager.initialize(ctx)
            AdConsentManager.initializePreferences(ctx)
        }
        currentActivityRef = WeakReference(activity)

        if (!initialized.compareAndSet(false, true)) {
            return
        }

        // Gather UMP consent asynchronously, then initialize MobileAds on IO dispatcher
        AdConsentManager.gatherConsent(activity) { canRequest ->
            if (!canRequest) {
                updateSnapshot { copy(lastDiagnosticMessage = "Ads paused pending privacy consent") }
                return@gatherConsent
            }
            scope.launch(Dispatchers.IO) {
                // Give camera viewfinder & GPS hardware priority on cold launch
                delay(900L)
                AdMobInitializer.initialize(ctx) {
                    scope.launch {
                        val usingTest = AdMobConfig.isUsingTestAds(
                            AdMobTestDeviceHelper.isCurrentDeviceProtectedAsTest(ctx),
                        )
                        updateSnapshot {
                            copy(
                                sdkInitialized = true,
                                isTestMode = usingTest,
                                lastDiagnosticMessage = if (usingTest) {
                                    "AdMob SDK ready (Test Mode)"
                                } else {
                                    "AdMob SDK ready"
                                },
                            )
                        }
                        preloadEligibleFormats()
                    }
                }
            }
        }
    }

    fun setActiveScreenRoute(route: String?, isFullScreenOverlay: Boolean = false) {
        isCameraSessionActive = route == null || route == "camera" || isFullScreenOverlay
    }

    fun setCaptureOrEditBusy(busy: Boolean) {
        isCaptureOrEditBusy = busy
    }

    fun refreshTestModeSnapshot(context: Context) {
        val usingTest = AdMobConfig.isUsingTestAds(
            AdMobTestDeviceHelper.isCurrentDeviceProtectedAsTest(context),
        )
        updateSnapshot { copy(isTestMode = usingTest) }
    }

    fun buildAdRequest(): AdRequest {
        val builder = AdRequest.Builder()
        if (AdConsentManager.state.value.preferNonPersonalizedAds) {
            val extras = Bundle().apply { putString("npa", "1") }
            builder.addNetworkExtrasBundle(AdMobAdapter::class.java, extras)
        }
        return builder.build()
    }

    fun isFormatEligible(context: Context? = appContext, format: AdMobConfig.AdFormat): Boolean {
        val isTestDevice = context?.let { AdMobTestDeviceHelper.isCurrentDeviceProtectedAsTest(it) } ?: false
        return AdMobConfig.isFormatEligibleToLoad(format = format, isTestDevice = isTestDevice)
    }

    fun canDisplayBanner(placement: BannerPlacement, context: Context? = appContext): Boolean {
        if (!isFormatEligible(context, AdMobConfig.AdFormat.BANNER)) return false
        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value
        val consent = AdConsentManager.state.value
        if (entitlements.isAdFree) return false
        if (!consent.canRequestAds) return false
        if (!_isOnline.value) return false
        return remote.isBannerAllowed(placement)
    }

    fun canDisplayNative(context: Context? = appContext): Boolean {
        if (!isFormatEligible(context, AdMobConfig.AdFormat.NATIVE)) return false
        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value
        val consent = AdConsentManager.state.value
        return !entitlements.isAdFree &&
            consent.canRequestAds &&
            remote.adsMasterEnabled &&
            !remote.maintenanceMode &&
            remote.nativeEnabled
    }

    fun isRewardedAvailable(context: Context? = appContext): Boolean {
        if (!isFormatEligible(context, AdMobConfig.AdFormat.REWARDED)) return false
        val remote = RemoteAdConfigRepository.config.value
        val consent = AdConsentManager.state.value
        return remote.adsMasterEnabled && !remote.maintenanceMode && remote.rewardedEnabled && consent.canRequestAds
    }

    fun reportBannerLoadState(loaded: Boolean, errorMessage: String? = null) {
        updateSnapshot {
            copy(
                bannerState = if (loaded) AdFormatLoadState.READY else AdFormatLoadState.FAILED,
                lastDiagnosticMessage = errorMessage ?: lastDiagnosticMessage,
            )
        }
    }

    fun preloadEligibleFormats() {
        val ctx = appContext ?: return
        if (!AdMobInitializer.isInitialized.value) return
        if (!_isOnline.value) {
            updateSnapshot {
                copy(
                    interstitialState = AdFormatLoadState.OFFLINE,
                    rewardedState = AdFormatLoadState.OFFLINE,
                    nativeState = AdFormatLoadState.OFFLINE,
                    appOpenState = AdFormatLoadState.OFFLINE,
                )
            }
            return
        }

        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value
        if (!remote.adsMasterEnabled || remote.maintenanceMode) {
            updateSnapshot {
                copy(
                    bannerState = AdFormatLoadState.DISABLED,
                    interstitialState = AdFormatLoadState.DISABLED,
                    rewardedState = AdFormatLoadState.DISABLED,
                    nativeState = AdFormatLoadState.DISABLED,
                    appOpenState = AdFormatLoadState.DISABLED,
                )
            }
            return
        }

        preloadJob?.cancel()
        preloadJob = scope.launch {
            if (!entitlements.isAdFree && remote.interstitialEnabled) {
                preloadInterstitial(ctx)
                delay(600L)
            } else {
                updateSnapshot { copy(interstitialState = AdFormatLoadState.DISABLED) }
            }

            if (remote.rewardedEnabled) {
                preloadRewarded(ctx)
                delay(600L)
            } else {
                updateSnapshot { copy(rewardedState = AdFormatLoadState.DISABLED) }
            }

            if (!entitlements.isAdFree && remote.appOpenEnabled) {
                preloadAppOpen(ctx)
                delay(600L)
            } else {
                updateSnapshot { copy(appOpenState = AdFormatLoadState.DISABLED) }
            }

            if (!entitlements.isAdFree && remote.nativeEnabled) {
                preloadNativeAd(ctx)
            } else {
                updateSnapshot { copy(nativeState = AdFormatLoadState.DISABLED) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. INTERSTITIAL ADS
    // -------------------------------------------------------------------------

    fun preloadInterstitial(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        if (!AdMobInitializer.isInitialized.value) return
        if (GeoShotPremiumManager.entitlements.value.isAdFree) return
        val remote = RemoteAdConfigRepository.config.value
        if (!remote.adsMasterEnabled || remote.maintenanceMode || !remote.interstitialEnabled ||
            !isFormatEligible(ctx, AdMobConfig.AdFormat.INTERSTITIAL)
        ) {
            updateSnapshot { copy(interstitialState = AdFormatLoadState.DISABLED) }
            return
        }
        if (!_isOnline.value) {
            updateSnapshot { copy(interstitialState = AdFormatLoadState.OFFLINE) }
            return
        }
        if (isLoadingInterstitial || interstitialAd != null) return

        isLoadingInterstitial = true
        updateSnapshot { copy(interstitialState = AdFormatLoadState.LOADING) }

        val unitId = AdMobTestDeviceHelper.resolveInterstitialAdUnitId(ctx)
        runCatching {
            InterstitialAd.load(
                ctx,
                unitId,
                buildAdRequest(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        isLoadingInterstitial = false
                        interstitialRetryAttempt = 0
                        interstitialAd = ad
                        updateSnapshot { copy(interstitialState = AdFormatLoadState.READY) }
                        Log.d(TAG, "Interstitial ad loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoadingInterstitial = false
                        interstitialAd = null
                        updateSnapshot {
                            copy(
                                interstitialState = AdFormatLoadState.FAILED,
                                lastDiagnosticMessage = "Interstitial unavailable: ${error.message}",
                            )
                        }
                        scheduleInterstitialRetry(ctx)
                    }
                },
            )
        }.onFailure {
            isLoadingInterstitial = false
            interstitialAd = null
            updateSnapshot { copy(interstitialState = AdFormatLoadState.FAILED) }
        }
    }

    private fun scheduleInterstitialRetry(ctx: Context) {
        if (interstitialRetryAttempt >= MAX_RETRY_ATTEMPTS || !_isOnline.value) return
        val backoff = AdFrequencyPolicy.computeRetryBackoffMs(interstitialRetryAttempt)
        interstitialRetryAttempt++
        interstitialRetryJob?.cancel()
        interstitialRetryJob = scope.launch {
            delay(backoff)
            preloadInterstitial(ctx)
        }
    }

    /**
     * Records a completed photo save silently without interrupting an active camera session.
     * Preloads an interstitial if eligible so a natural post-camera transition is ready.
     */
    fun recordCompletedPhotoSave(context: Context? = appContext) {
        completedSaveCounter++
        hasPendingSavesForTransition = true
        if (interstitialAd == null) {
            preloadInterstitial(context)
        }
    }

    /**
     * Evaluates a frequency-capped interstitial when the user leaves Camera for Gallery or
     * Stamp Studio after completing photo saves. Never interrupts capture or repeats on every shot.
     */
    fun onTransitionFromCamera(activity: Activity?) {
        if (!hasPendingSavesForTransition) return
        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value
        val cadence = remote.interstitialCapturesInterval.coerceAtLeast(2)
        val hasEnoughSaves = completedSaveCounter >= cadence
        if (!hasEnoughSaves) {
            preloadInterstitial(activity)
            return
        }
        val eligible = AdFrequencyPolicy.shouldShowInterstitial(
            completedCount = cadence,
            cadence = cadence,
            lastShownAtMs = lastInterstitialShownAtMs,
            minCooldownMs = remote.interstitialMinCooldownMs,
            nowMs = System.currentTimeMillis(),
            isAdFree = entitlements.isAdFree,
            isFormatEnabled = remote.adsMasterEnabled && !remote.maintenanceMode && remote.interstitialEnabled,
            isCameraSessionActive = isCameraSessionActive || isCaptureOrEditBusy,
            isAnotherFullScreenAdShowing = isShowingFullScreenAd.get(),
            sessionShownCount = sessionInterstitialsShown,
            sessionStartedAtMs = sessionStartedAtMs,
            launchGracePeriodMs = AdFrequencyPolicy.LAUNCH_GRACE_PERIOD_MS,
        )
        if (!eligible) {
            preloadInterstitial(activity)
            return
        }
        hasPendingSavesForTransition = false
        completedSaveCounter = 0
        showInterstitialInternal(activity, bypassFrequencyCap = false)
    }

    /**
     * Called ONLY after a completed photo-saving or export workflow outside active capture.
     * Frequency-capped and never interrupts active capture or editing.
     */
    fun onPhotoWorkflowCompleted(activity: Activity?, isExportWorkflow: Boolean = false) {
        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value
        val count = if (isExportWorkflow) {
            ++completedExportCounter
        } else {
            ++completedSaveCounter
        }
        val cadence = if (isExportWorkflow) {
            remote.interstitialExportsInterval
        } else {
            remote.interstitialCapturesInterval
        }

        val eligible = AdFrequencyPolicy.shouldShowInterstitial(
            completedCount = count,
            cadence = cadence,
            lastShownAtMs = lastInterstitialShownAtMs,
            minCooldownMs = remote.interstitialMinCooldownMs,
            nowMs = System.currentTimeMillis(),
            isAdFree = entitlements.isAdFree,
            isFormatEnabled = remote.adsMasterEnabled && !remote.maintenanceMode && remote.interstitialEnabled,
            isCameraSessionActive = isCameraSessionActive || isCaptureOrEditBusy,
            isAnotherFullScreenAdShowing = isShowingFullScreenAd.get(),
            sessionShownCount = sessionInterstitialsShown,
            sessionStartedAtMs = sessionStartedAtMs,
            launchGracePeriodMs = AdFrequencyPolicy.LAUNCH_GRACE_PERIOD_MS,
        )
        if (!eligible) {
            preloadInterstitial(activity)
            return
        }
        showInterstitialInternal(activity, bypassFrequencyCap = false)
    }

    /**
     * Developer QA preview trigger (used in Settings Ad Diagnostics card in TEST mode only).
     */
    fun showTestInterstitialPreview(
        activity: Activity?,
        onUnavailable: (String) -> Unit = {},
    ) {
        if (!AdMobConfig.isUsingTestAds(activity?.let { AdMobTestDeviceHelper.isCurrentDeviceProtectedAsTest(it) } ?: true)) {
            onUnavailable("Preview trigger is available in Test Mode only")
            return
        }
        showInterstitialInternal(activity, bypassFrequencyCap = true, onUnavailable = onUnavailable)
    }

    private fun showInterstitialInternal(
        activity: Activity?,
        bypassFrequencyCap: Boolean,
        onUnavailable: (String) -> Unit = {},
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onUnavailable("No active screen available")
            return
        }
        if (!AdMobInitializer.isInitialized.value) {
            onUnavailable("AdMob SDK is still initializing")
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity)
            onUnavailable("Interstitial test ad is loading — try again in a moment")
            return
        }
        if (!isShowingFullScreenAd.compareAndSet(false, true)) {
            onUnavailable("Another full-screen ad is currently displayed")
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                if (!bypassFrequencyCap) {
                    lastInterstitialShownAtMs = System.currentTimeMillis()
                    sessionInterstitialsShown++
                }
                updateSnapshot { copy(interstitialState = AdFormatLoadState.IDLE) }
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd.set(false)
                interstitialAd = null
                preloadInterstitial(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd.set(false)
                interstitialAd = null
                preloadInterstitial(activity)
                onUnavailable(adError.message)
            }
        }
        ad.show(activity)
    }

    // -------------------------------------------------------------------------
    // 3. REWARDED VIDEO ADS
    // -------------------------------------------------------------------------

    fun preloadRewarded(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        if (!AdMobInitializer.isInitialized.value) return
        val remote = RemoteAdConfigRepository.config.value
        if (!remote.adsMasterEnabled || remote.maintenanceMode || !remote.rewardedEnabled ||
            !isFormatEligible(ctx, AdMobConfig.AdFormat.REWARDED)
        ) {
            updateSnapshot { copy(rewardedState = AdFormatLoadState.DISABLED) }
            return
        }
        if (!_isOnline.value) {
            updateSnapshot { copy(rewardedState = AdFormatLoadState.OFFLINE) }
            return
        }
        if (isLoadingRewarded || rewardedAd != null) return

        isLoadingRewarded = true
        updateSnapshot { copy(rewardedState = AdFormatLoadState.LOADING) }

        val unitId = AdMobTestDeviceHelper.resolveRewardedAdUnitId(ctx)
        runCatching {
            RewardedAd.load(
                ctx,
                unitId,
                buildAdRequest(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        isLoadingRewarded = false
                        rewardedRetryAttempt = 0
                        rewardedAd = ad
                        updateSnapshot { copy(rewardedState = AdFormatLoadState.READY) }
                        Log.d(TAG, "Rewarded video ad loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoadingRewarded = false
                        rewardedAd = null
                        updateSnapshot {
                            copy(
                                rewardedState = AdFormatLoadState.FAILED,
                                lastDiagnosticMessage = "Rewarded video unavailable: ${error.message}",
                            )
                        }
                        scheduleRewardedRetry(ctx)
                    }
                },
            )
        }.onFailure {
            isLoadingRewarded = false
            rewardedAd = null
            updateSnapshot { copy(rewardedState = AdFormatLoadState.FAILED) }
        }
    }

    private fun scheduleRewardedRetry(ctx: Context) {
        if (rewardedRetryAttempt >= MAX_RETRY_ATTEMPTS || !_isOnline.value) return
        val backoff = AdFrequencyPolicy.computeRetryBackoffMs(rewardedRetryAttempt)
        rewardedRetryAttempt++
        rewardedRetryJob?.cancel()
        rewardedRetryJob = scope.launch {
            delay(backoff)
            preloadRewarded(ctx)
        }
    }

    /**
     * Presents a voluntary Rewarded Video Ad.
     * [onRewardEarned] is invoked ONLY after Google Mobile Ads confirms successful completion.
     */
    fun showRewardedAd(
        activity: Activity?,
        onRewardEarned: () -> Unit,
        onUnavailable: (String) -> Unit = {},
        onDismissedWithoutReward: () -> Unit = {},
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onUnavailable("Unable to display ad right now")
            return
        }
        if (!isRewardedAvailable()) {
            onUnavailable("Rewarded ads are currently disabled")
            return
        }
        if (!_isOnline.value) {
            onUnavailable("Connect to the internet to watch a short rewarded video")
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity)
            onUnavailable("Rewarded video is loading — please try again in a few seconds")
            return
        }
        if (!isShowingFullScreenAd.compareAndSet(false, true)) {
            onUnavailable("Another ad is currently open")
            return
        }

        var earnedReward = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedAd = null
                // Watching a rewarded ad resets the full-screen interstitial cooldown so no back-to-back ads appear
                lastInterstitialShownAtMs = System.currentTimeMillis()
                updateSnapshot { copy(rewardedState = AdFormatLoadState.IDLE) }
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd.set(false)
                rewardedAd = null
                if (!earnedReward) {
                    onDismissedWithoutReward()
                }
                preloadRewarded(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd.set(false)
                rewardedAd = null
                preloadRewarded(activity)
                onUnavailable(adError.message)
            }
        }

        ad.show(activity) {
            // Verified completion callback from Google Mobile Ads SDK
            earnedReward = true
            onRewardEarned()
        }
    }

    // -------------------------------------------------------------------------
    // 4. NATIVE ADS
    // -------------------------------------------------------------------------

    fun preloadNativeAd(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        if (!AdMobInitializer.isInitialized.value) return
        if (!canDisplayNative(ctx)) {
            destroyNativeAd()
            updateSnapshot { copy(nativeState = AdFormatLoadState.DISABLED) }
            return
        }
        if (!_isOnline.value) {
            updateSnapshot { copy(nativeState = AdFormatLoadState.OFFLINE) }
            return
        }
        if (isLoadingNative || _nativeAd.value != null) return

        isLoadingNative = true
        updateSnapshot { copy(nativeState = AdFormatLoadState.LOADING) }

        val unitId = AdMobTestDeviceHelper.resolveNativeAdUnitId(ctx)
        runCatching {
            val videoOptions = VideoOptions.Builder()
                .setStartMuted(true)
                .build()
            val adOptions = NativeAdOptions.Builder()
                .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                .setVideoOptions(videoOptions)
                .build()

            val adLoader = AdLoader.Builder(ctx, unitId)
                .forNativeAd { loadedAd ->
                    isLoadingNative = false
                    nativeRetryAttempt = 0
                    val previous = _nativeAd.value
                    _nativeAd.value = loadedAd
                    previous?.destroy()
                    updateSnapshot { copy(nativeState = AdFormatLoadState.READY) }
                    Log.d(TAG, "Native ad loaded")
                }
                .withAdListener(
                    object : AdListener() {
                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoadingNative = false
                            updateSnapshot {
                                copy(
                                    nativeState = AdFormatLoadState.FAILED,
                                    lastDiagnosticMessage = "Native ad unavailable: ${error.message}",
                                )
                            }
                            scheduleNativeRetry(ctx)
                        }
                    },
                )
                .withNativeAdOptions(adOptions)
                .build()

            adLoader.loadAd(buildAdRequest())
        }.onFailure {
            isLoadingNative = false
            updateSnapshot { copy(nativeState = AdFormatLoadState.FAILED) }
        }
    }

    private fun scheduleNativeRetry(ctx: Context) {
        if (nativeRetryAttempt >= MAX_RETRY_ATTEMPTS || !_isOnline.value) return
        val backoff = AdFrequencyPolicy.computeRetryBackoffMs(nativeRetryAttempt)
        nativeRetryAttempt++
        nativeRetryJob?.cancel()
        nativeRetryJob = scope.launch {
            delay(backoff)
            preloadNativeAd(ctx)
        }
    }

    fun destroyNativeAd() {
        val old = _nativeAd.value
        _nativeAd.value = null
        old?.destroy()
    }

    // -------------------------------------------------------------------------
    // 5. APP OPEN ADS
    // -------------------------------------------------------------------------

    fun preloadAppOpen(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        if (!AdMobInitializer.isInitialized.value) return
        if (GeoShotPremiumManager.entitlements.value.isAdFree) return
        val remote = RemoteAdConfigRepository.config.value
        if (!remote.adsMasterEnabled || remote.maintenanceMode || !remote.appOpenEnabled ||
            !isFormatEligible(ctx, AdMobConfig.AdFormat.APP_OPEN)
        ) {
            updateSnapshot { copy(appOpenState = AdFormatLoadState.DISABLED) }
            return
        }
        if (!_isOnline.value) {
            updateSnapshot { copy(appOpenState = AdFormatLoadState.OFFLINE) }
            return
        }
        if (isLoadingAppOpen || appOpenAd != null) return

        isLoadingAppOpen = true
        updateSnapshot { copy(appOpenState = AdFormatLoadState.LOADING) }

        val unitId = AdMobTestDeviceHelper.resolveAppOpenAdUnitId(ctx)
        runCatching {
            AppOpenAd.load(
                ctx,
                unitId,
                buildAdRequest(),
                object : AppOpenAd.AppOpenAdLoadCallback() {
                    override fun onAdLoaded(ad: AppOpenAd) {
                        isLoadingAppOpen = false
                        appOpenRetryAttempt = 0
                        appOpenAd = ad
                        appOpenLoadedAtMs = System.currentTimeMillis()
                        updateSnapshot { copy(appOpenState = AdFormatLoadState.READY) }
                        Log.d(TAG, "App Open ad loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoadingAppOpen = false
                        appOpenAd = null
                        appOpenLoadedAtMs = 0L
                        updateSnapshot {
                            copy(
                                appOpenState = AdFormatLoadState.FAILED,
                                lastDiagnosticMessage = "App Open unavailable: ${error.message}",
                            )
                        }
                        scheduleAppOpenRetry(ctx)
                    }
                },
            )
        }.onFailure {
            isLoadingAppOpen = false
            appOpenAd = null
            updateSnapshot { copy(appOpenState = AdFormatLoadState.FAILED) }
        }
    }

    private fun scheduleAppOpenRetry(ctx: Context) {
        if (appOpenRetryAttempt >= MAX_RETRY_ATTEMPTS || !_isOnline.value) return
        val backoff = AdFrequencyPolicy.computeRetryBackoffMs(appOpenRetryAttempt)
        appOpenRetryAttempt++
        appOpenRetryJob?.cancel()
        appOpenRetryJob = scope.launch {
            delay(backoff)
            preloadAppOpen(ctx)
        }
    }

    fun showAppOpenIfEligible(
        activity: Activity?,
        bypassFrequencyForTestPreview: Boolean = false,
        onUnavailable: (String) -> Unit = {},
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onUnavailable("No active activity")
            return
        }
        val remote = RemoteAdConfigRepository.config.value
        val entitlements = GeoShotPremiumManager.entitlements.value

        if (!bypassFrequencyForTestPreview) {
            val eligible = AdFrequencyPolicy.shouldShowAppOpen(
                hasBeenBackgroundedOnce = hasBeenBackgroundedOnce,
                loadedAtMs = appOpenLoadedAtMs,
                lastShownAtMs = lastAppOpenShownAtMs,
                minCooldownMs = remote.appOpenMinCooldownMs,
                nowMs = System.currentTimeMillis(),
                isAdFree = entitlements.isAdFree,
                isFormatEnabled = remote.adsMasterEnabled && !remote.maintenanceMode && remote.appOpenEnabled,
                isCameraSessionActive = isCameraSessionActive || isCaptureOrEditBusy,
                isAnotherFullScreenAdShowing = isShowingFullScreenAd.get(),
                lastBackgroundedAtMs = lastBackgroundedAtMs,
                minBackgroundDurationMs = AdFrequencyPolicy.MIN_BACKGROUND_DURATION_FOR_APP_OPEN_MS,
            )
            if (!eligible) {
                if (appOpenAd == null) preloadAppOpen(activity)
                return
            }
        } else if (!AdMobConfig.isUsingTestAds(AdMobTestDeviceHelper.isCurrentDeviceProtectedAsTest(activity))) {
            onUnavailable("Preview trigger is available in Test Mode only")
            return
        }

        val ad = appOpenAd
        if (ad == null) {
            preloadAppOpen(activity)
            onUnavailable("App Open test ad is loading — try again in a moment")
            return
        }

        if (!isShowingFullScreenAd.compareAndSet(false, true)) {
            onUnavailable("Another full-screen ad is currently displayed")
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                appOpenAd = null
                appOpenLoadedAtMs = 0L
                if (!bypassFrequencyForTestPreview) {
                    val now = System.currentTimeMillis()
                    lastAppOpenShownAtMs = now
                    // Share cooldown with interstitials so returning users never get back-to-back full-screen ads
                    lastInterstitialShownAtMs = now
                }
                updateSnapshot { copy(appOpenState = AdFormatLoadState.IDLE) }
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd.set(false)
                appOpenAd = null
                preloadAppOpen(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd.set(false)
                appOpenAd = null
                preloadAppOpen(activity)
                onUnavailable(adError.message)
            }
        }
        ad.show(activity)
    }

    // -------------------------------------------------------------------------
    // Activity Lifecycle & Foreground / Background Transitions
    // -------------------------------------------------------------------------

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        currentActivityRef = WeakReference(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        val wasInBackground = startedActivityCount == 0 && !isChangingConfigurations
        startedActivityCount++
        currentActivityRef = WeakReference(activity)
        if (wasInBackground && hasBeenBackgroundedOnce) {
            // Eligible foreground resume: show App Open only if away long enough, not on Camera, & cooldown satisfied
            scope.launch {
                delay(250L)
                showAppOpenIfEligible(currentActivityRef?.get())
            }
        }
    }

    override fun onActivityResumed(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) {
        isChangingConfigurations = activity.isChangingConfigurations
        startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
        if (startedActivityCount == 0 && !isChangingConfigurations) {
            hasBeenBackgroundedOnce = true
            lastBackgroundedAtMs = System.currentTimeMillis()
        }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    // -------------------------------------------------------------------------
    // Network Connectivity Monitor
    // -------------------------------------------------------------------------

    private fun registerConnectivityMonitor(context: Context) {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            _isOnline.value = checkCurrentNetworkOnline(cm)
            updateSnapshot { copy(isOnline = _isOnline.value) }

            cm.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val wasOffline = !_isOnline.value
                        _isOnline.value = true
                        scope.launch {
                            updateSnapshot { copy(isOnline = true) }
                            if (wasOffline && AdMobInitializer.isInitialized.value) {
                                interstitialRetryAttempt = 0
                                rewardedRetryAttempt = 0
                                nativeRetryAttempt = 0
                                appOpenRetryAttempt = 0
                                preloadEligibleFormats()
                            }
                        }
                    }

                    override fun onLost(network: Network) {
                        val stillOnline = checkCurrentNetworkOnline(cm)
                        _isOnline.value = stillOnline
                        scope.launch {
                            updateSnapshot { copy(isOnline = stillOnline) }
                        }
                    }
                },
            )
        }.onFailure {
            _isOnline.value = true
        }
    }

    private fun checkCurrentNetworkOnline(cm: ConnectivityManager): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private inline fun updateSnapshot(block: AdManagerSnapshot.() -> AdManagerSnapshot) {
        _snapshot.value = _snapshot.value.block()
    }
}
