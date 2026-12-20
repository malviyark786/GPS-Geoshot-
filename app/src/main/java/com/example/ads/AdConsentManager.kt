package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AdConsentState(
    val isReady: Boolean = false,
    val canRequestAds: Boolean = true,
    val isPrivacyOptionsRequired: Boolean = false,
    val preferNonPersonalizedAds: Boolean = false,
    val lastStatusLabel: String = "Checking consent…",
)

/**
 * Manages Google UMP (User Messaging Platform) privacy consent and user preference
 * for personalized vs. non-personalized advertisements.
 *
 * Non-blocking by design: consent gathering runs asynchronously so GPS acquisition
 * and CameraX startup are never delayed. If UMP fails or the device is offline,
 * the app continues operating normally.
 */
object AdConsentManager {
    private const val TAG = "GeoShotConsent"
    private const val PREFS_NAME = "geoshot_ad_consent_prefs"
    private const val KEY_NON_PERSONALIZED = "prefer_non_personalized_ads"

    private val _state = MutableStateFlow(AdConsentState())
    val state: StateFlow<AdConsentState> = _state.asStateFlow()

    @Volatile
    private var consentInformation: ConsentInformation? = null

    fun initializePreferences(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nonPersonalized = prefs.getBoolean(KEY_NON_PERSONALIZED, false)
        _state.value = _state.value.copy(preferNonPersonalizedAds = nonPersonalized)
    }

    fun setPreferNonPersonalizedAds(context: Context, nonPersonalized: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_NON_PERSONALIZED, nonPersonalized).apply()
        _state.value = _state.value.copy(preferNonPersonalizedAds = nonPersonalized)
    }

    /**
     * Requests UMP consent status asynchronously and presents the Google consent form
     * only if legally required for the user's region (e.g., EEA, UK, or US state privacy laws).
     */
    fun gatherConsent(
        activity: Activity,
        onConsentComplete: (canRequestAds: Boolean) -> Unit,
    ) {
        initializePreferences(activity)
        if (activity.isFinishing || activity.isDestroyed) {
            onConsentComplete(_state.value.canRequestAds)
            return
        }
        runCatching {
            val info = UserMessagingPlatform.getConsentInformation(activity)
            consentInformation = info

            val params = ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build()

            info.requestConsentInfoUpdate(
                activity,
                params,
                {
                    if (activity.isFinishing || activity.isDestroyed) {
                        val canReq = info.canRequestAds()
                        updateStateFromInfo(info, "Ready")
                        onConsentComplete(canReq)
                        return@requestConsentInfoUpdate
                    }
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        if (formError != null) {
                            Log.w(TAG, "UMP form error (${formError.errorCode}): ${formError.message}")
                        }
                        val canReq = info.canRequestAds()
                        updateStateFromInfo(
                            info = info,
                            label = if (canReq) "Consent verified" else "Limited consent",
                        )
                        onConsentComplete(canReq)
                    }
                },
                { requestError ->
                    Log.w(TAG, "UMP consent update failed (${requestError.errorCode}): ${requestError.message}")
                    val canReq = info.canRequestAds()
                    updateStateFromInfo(info, "Offline / default policy")
                    onConsentComplete(canReq)
                },
            )
        }.onFailure { err ->
            Log.w(TAG, "UMP unavailable: ${err.message}")
            _state.value = _state.value.copy(
                isReady = true,
                canRequestAds = true,
                isPrivacyOptionsRequired = false,
                lastStatusLabel = "Default privacy mode",
            )
            onConsentComplete(true)
        }
    }

    /**
     * Re-opens the Google UMP privacy options form from Settings so users can
     * review or withdraw consent at any time.
     */
    fun showPrivacyOptionsForm(
        activity: Activity,
        onComplete: (message: String) -> Unit,
    ) {
        runCatching {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                val info = consentInformation ?: UserMessagingPlatform.getConsentInformation(activity)
                updateStateFromInfo(info, if (formError == null) "Preferences updated" else "Unavailable")
                if (formError != null) {
                    Log.w(TAG, "Privacy options form unavailable: ${formError.message}")
                    onComplete("Regional UMP form not required in your area. You can toggle Non-Personalized Ads below.")
                } else {
                    onComplete("Ad privacy preferences updated")
                }
            }
        }.onFailure {
            onComplete("Privacy options can be adjusted using the Non-Personalized Ads toggle below.")
        }
    }

    private fun updateStateFromInfo(info: ConsentInformation, label: String) {
        val privacyRequired =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        _state.value = _state.value.copy(
            isReady = true,
            canRequestAds = info.canRequestAds(),
            isPrivacyOptionsRequired = privacyRequired,
            lastStatusLabel = label,
        )
    }
}
