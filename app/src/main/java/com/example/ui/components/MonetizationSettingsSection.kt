package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ads.AdConsentManager
import com.example.ads.AdFormatLoadState
import com.example.ads.AdManager
import com.example.ads.AdMobConfig
import com.example.ads.AdMobTestDeviceHelper
import com.example.ads.GeoShotPremiumManager
import com.example.ui.theme.LocalGeoLensColors

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Combined Monetization, Rewarded Perks, GeoShot Premium (Coming Soon),
 * Privacy & UMP Consent, and AdMob 5-Format Diagnostics section for Stamp Studio / Settings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonetizationAndPrivacySettingsSection(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val extended = LocalGeoLensColors.current

    val entitlements by GeoShotPremiumManager.entitlements.collectAsStateWithLifecycle()
    val consentState by AdConsentManager.state.collectAsStateWithLifecycle()
    val adSnapshot by AdManager.snapshot.collectAsStateWithLifecycle()

    var showRewardedOfferDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var testDeviceEnabled by remember(context) {
        mutableStateOf(AdMobTestDeviceHelper.isThisDeviceMarkedAsTest(context))
    }
    val deviceTestId = remember(context) {
        AdMobTestDeviceHelper.computeDeviceTestId(context).orEmpty()
    }

    val templatesUnlocked = entitlements.hasPremiumTemplateAccess()
    val exportPassUnlocked = entitlements.hasBonusExportAccess()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Voluntary Rewarded Video Bonus Card
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "VOLUNTARY REWARDED PERKS",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rewarded_perks_card"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.rewarded_templates_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (templatesUnlocked && exportPassUnlocked) {
                                    "Active • 24h Bonus Stamp Perks & Bonus GPS Verification Report Export unlocked"
                                } else {
                                    "Optionally watch a short video ad to unlock 24h bonus templates & GPS report exports"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (templatesUnlocked && exportPassUnlocked) {
                                    extended.gpsLock
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    Button(
                        onClick = { showRewardedOfferDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("studio_watch_rewarded_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (templatesUnlocked) {
                                "Extend 24h Bonus Pass (Watch Optional Ad)"
                            } else {
                                "Unlock 24h Bonus Perks (Optional Ad)"
                            },
                        )
                    }
                }
            }
        }

        // 2. Privacy Policy & Google UMP Ad Consent Card
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.settings_privacy_section).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_consent_card"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = !consentState.preferNonPersonalizedAds
                                AdConsentManager.setPreferNonPersonalizedAds(context, next)
                                Toast.makeText(
                                    context,
                                    if (next) "Non-personalized ads enabled" else "Standard ad personalization enabled",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = if (consentState.preferNonPersonalizedAds) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_npa_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_npa_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = consentState.preferNonPersonalizedAds,
                            onCheckedChange = { enabled ->
                                AdConsentManager.setPreferNonPersonalizedAds(context, enabled)
                            },
                            modifier = Modifier.testTag("toggle_non_personalized_ads"),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showPrivacyPolicyDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("open_privacy_policy_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Policy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_privacy_policy_action),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (activity != null) {
                                    AdConsentManager.showPrivacyOptionsForm(activity) { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("manage_ump_consent_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PrivacyTip,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_ump_consent_action),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        // 4. AdMob Test Mode Protection & 5-Format Verification Diagnostics (Debug / Pre-Launch Test Mode Only)
        val showDeveloperAdDiagnostics =
            BuildConfig.DEBUG || AdMobConfig.ACTIVE_ENVIRONMENT == AdMobConfig.AdEnvironment.TEST
        if (showDeveloperAdDiagnostics) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ADMOB TEST MODE & DIAGNOSTICS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (adSnapshot.isTestMode) extended.gpsLockContainer else MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = if (adSnapshot.isTestMode) "TEST ADS ACTIVE" else "PRODUCTION",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (adSnapshot.isTestMode) extended.gpsLock else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admob_diagnostics_card"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Live 5-format status pills
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AdStatusPill("Banner", adSnapshot.bannerState)
                        AdStatusPill("Interstitial", adSnapshot.interstitialState)
                        AdStatusPill("Rewarded", adSnapshot.rewardedState)
                        AdStatusPill("Native", adSnapshot.nativeState)
                        AdStatusPill("App Open", adSnapshot.appOpenState)
                    }

                    // Test Mode preview triggers so developer can verify all full-screen test formats on demand
                    if (adSnapshot.isTestMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    AdManager.showTestInterstitialPreview(activity) { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("test_interstitial_preview_button"),
                            ) {
                                Text("Test Interstitial", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    AdManager.showAppOpenIfEligible(
                                        activity = activity,
                                        bypassFrequencyForTestPreview = true,
                                    ) { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("test_app_open_preview_button"),
                            ) {
                                Text("Test App Open", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = !testDeviceEnabled
                                testDeviceEnabled = next
                                AdMobTestDeviceHelper.setThisDeviceMarkedAsTest(context, next)
                                Toast.makeText(
                                    context,
                                    if (next) "Test Ad mode enabled for this device" else "Device test override turned off",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = if (testDeviceEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use Test Ads on This Device",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Prevents self-impressions and invalid traffic during development",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = testDeviceEnabled,
                            onCheckedChange = { enabled ->
                                testDeviceEnabled = enabled
                                AdMobTestDeviceHelper.setThisDeviceMarkedAsTest(context, enabled)
                            },
                            modifier = Modifier.testTag("toggle_admob_test_device"),
                        )
                    }

                    if (deviceTestId.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Test Device Hash ID (add to strings.xml → admob_test_device_ids):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = deviceTestId,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = extended.gpsLock,
                        )
                        OutlinedButton(
                            onClick = {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(
                                    ClipData.newPlainText("AdMob Test Device ID", deviceTestId),
                                )
                                Toast.makeText(
                                    context,
                                    "Test Device ID copied",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("copy_admob_test_device_id_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy Test Device ID",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copy Test Device ID")
                        }
                    }
                }
            }
        }
        }
    }

    if (showRewardedOfferDialog) {
        RewardedOfferDialog(
            title = stringResource(R.string.rewarded_templates_title),
            rewardDescription = stringResource(R.string.rewarded_templates_desc),
            onWatchAd = {
                showRewardedOfferDialog = false
                AdManager.showRewardedAd(
                    activity = activity,
                    onRewardEarned = {
                        GeoShotPremiumManager.grantRewardedTemplateUnlock(context)
                        GeoShotPremiumManager.grantRewardedBonusExportUnlock(context)
                        Toast.makeText(
                            context,
                            "Reward unlocked! 24h Bonus Perks & GPS Report Export active.",
                            Toast.LENGTH_LONG,
                        ).show()
                    },
                    onUnavailable = { reason ->
                        Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                    },
                    onDismissedWithoutReward = {
                        Toast.makeText(
                            context,
                            "Video closed early — watch until completion to unlock reward.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            },
            onDismiss = { showRewardedOfferDialog = false },
        )
    }

    if (showPrivacyPolicyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicyDialog = false })
    }
}

@Composable
private fun AdStatusPill(
    label: String,
    state: AdFormatLoadState,
) {
    val extended = LocalGeoLensColors.current
    val (color, statusText) = when (state) {
        AdFormatLoadState.READY -> extended.gpsLock to "Ready"
        AdFormatLoadState.LOADING -> MaterialTheme.colorScheme.primary to "Loading"
        AdFormatLoadState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant to "Offline"
        AdFormatLoadState.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant to "Off"
        AdFormatLoadState.FAILED -> MaterialTheme.colorScheme.error to "Retry"
        AdFormatLoadState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant to "Standby"
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.75.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = "$label: $statusText",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
