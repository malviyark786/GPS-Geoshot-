package com.example.ads

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object AdMobTestDeviceHelper {
    private const val PREFS_NAME = "locashot_admob_test_prefs"
    private const val KEY_THIS_DEVICE_TEST = "this_device_is_test"

    // Official Google AdMob test ad unit IDs (safe for testing, zero invalid traffic risk)
    private const val TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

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
        // Default to true in debug builds so development never triggers live ad impressions
        val value = prefs.getBoolean(KEY_THIS_DEVICE_TEST, BuildConfig.DEBUG)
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
    }

    fun getConfiguredTestDeviceIds(context: Context): List<String> {
        val raw = context.getString(R.string.admob_test_device_ids)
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
        if (BuildConfig.DEBUG || isThisDeviceMarkedAsTest(context)) return true
        val currentHash = computeDeviceTestId(context) ?: return false
        val configured = context.getString(R.string.admob_test_device_ids)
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
            Log.d("LocaShotAds", "AdMob test devices configured (${testIds.size} entries)")
        }
    }

    fun resolveBannerAdUnitId(context: Context): String {
        return if (isCurrentDeviceProtectedAsTest(context)) {
            TEST_BANNER_UNIT_ID
        } else {
            context.getString(R.string.admob_banner_unit_id)
        }
    }

    fun resolveInterstitialAdUnitId(context: Context): String {
        return if (isCurrentDeviceProtectedAsTest(context)) {
            TEST_INTERSTITIAL_UNIT_ID
        } else {
            context.getString(R.string.admob_interstitial_unit_id)
        }
    }
}

object AdMobInitializer {
    private val started = AtomicBoolean(false)
    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    /**
     * Must be invoked from a background thread (Dispatchers.IO) so MobileAds SDK
     * initialization never blocks the UI thread or causes ANRs.
     */
    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (started.compareAndSet(false, true)) {
            runCatching {
                AdMobTestDeviceHelper.applyTestDeviceConfiguration(appContext)
                MobileAds.initialize(appContext) {
                    _isInitialized.value = true
                    Log.d("LocaShotAds", "Google Mobile Ads SDK initialized")
                }
            }.onFailure { err ->
                Log.w("LocaShotAds", "MobileAds initialization skipped: ${err.message}")
            }
        }
    }
}

/**
 * Manages preloading and frequency-capped presentation of Interstitial Ads
 * so ads appear naturally after saving multiple photos without disrupting capture flow.
 */
class InterstitialAdController(
    private val context: Context,
    private val capturesPerInterstitial: Int = 3,
    private val minCooldownMillis: Long = 90_000L,
) {
    private var interstitialAd: InterstitialAd? = null
    private var isLoading: Boolean = false
    private var savedPhotoCounter: Int = 0
    private var lastShownAtMillis: Long = 0L

    fun preload() {
        if (!AdMobInitializer.isInitialized.value) return
        if (isLoading || interstitialAd != null) return
        isLoading = true
        val adUnitId = AdMobTestDeviceHelper.resolveInterstitialAdUnitId(context)
        val request = AdRequest.Builder().build()

        runCatching {
            InterstitialAd.load(
                context.applicationContext,
                adUnitId,
                request,
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        isLoading = false
                        interstitialAd = ad
                        Log.d("LocaShotAds", "Interstitial ad loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoading = false
                        interstitialAd = null
                        Log.d("LocaShotAds", "Interstitial failed to load: ${error.message}")
                    }
                },
            )
        }.onFailure {
            isLoading = false
            interstitialAd = null
        }
    }

    fun onPhotoSaved(activity: Activity?) {
        savedPhotoCounter++
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        if (!AdMobInitializer.isInitialized.value) return

        val now = System.currentTimeMillis()
        val cooldownSatisfied = (now - lastShownAtMillis) >= minCooldownMillis
        val reachedCadence = savedPhotoCounter % capturesPerInterstitial == 0

        if (!reachedCadence || !cooldownSatisfied) {
            preload()
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preload()
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                lastShownAtMillis = System.currentTimeMillis()
            }

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                preload()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                preload()
            }
        }

        ad.show(activity)
    }
}
