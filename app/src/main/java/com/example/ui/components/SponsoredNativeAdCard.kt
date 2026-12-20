package com.example.ui.components

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdConsentManager
import com.example.ads.AdManager
import com.example.ads.AdMobInitializer
import com.example.ads.GeoShotPremiumManager
import com.example.ads.RemoteAdConfigRepository
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Policy-compliant Google AdMob Native Ad card for Gallery / Photo History screens.
 *
 * - Clearly marked as "Sponsored" + "Ad" per AdMob & Google Play policies.
 * - Uses genuine [NativeAdView] asset registration (headline, body, advertiser, icon, CTA).
 * - Automatically collapses to 0dp when unavailable, offline, ad-free Premium, or disabled.
 */
@Composable
fun SponsoredNativeAdCard(
    modifier: Modifier = Modifier,
) {
    if (LocalInspectionMode.current) return

    val context = LocalContext.current
    val adsInitialized by AdMobInitializer.isInitialized.collectAsStateWithLifecycle()
    val entitlements by GeoShotPremiumManager.entitlements.collectAsStateWithLifecycle()
    val remoteConfig by RemoteAdConfigRepository.config.collectAsStateWithLifecycle()
    val consentState by AdConsentManager.state.collectAsStateWithLifecycle()
    val isOnline by AdManager.isOnline.collectAsStateWithLifecycle()
    val nativeAd by AdManager.nativeAd.collectAsStateWithLifecycle()

    val canShow = adsInitialized &&
        !entitlements.isAdFree &&
        consentState.canRequestAds &&
        remoteConfig.adsMasterEnabled &&
        !remoteConfig.maintenanceMode &&
        remoteConfig.nativeEnabled &&
        isOnline &&
        AdManager.isFormatEligible(context, com.example.ads.AdMobConfig.AdFormat.NATIVE)

    LaunchedEffect(canShow) {
        if (canShow && nativeAd == null) {
            AdManager.preloadNativeAd(context)
        }
    }

    val loadedAd = nativeAd ?: return
    if (!canShow) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("sponsored_native_ad_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        AndroidView(
            factory = { ctx -> buildSponsoredNativeAdView(ctx) },
            update = { adView ->
                if (adView.tag !== loadedAd) {
                    runCatching {
                        bindNativeAdAssets(adView, loadedAd)
                        adView.tag = loadedAd
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun buildSponsoredNativeAdView(context: Context): NativeAdView {
    fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics,
    ).toInt()

    val nativeAdView = NativeAdView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    // Top row: Prominent "Sponsored" & "Ad" attribution pills
    val badgeRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    val adBadge = TextView(context).apply {
        text = "Ad"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#101317"))
        setPadding(dp(6), dp(2), dp(6), dp(2))
        background = GradientDrawable().apply {
            setColor(AndroidColor.parseColor("#F5AD27"))
            cornerRadius = dp(4).toFloat()
        }
    }

    val sponsoredLabel = TextView(context).apply {
        text = "Sponsored"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#9BA7B4"))
        setPadding(dp(8), 0, 0, 0)
    }

    val advertiserView = TextView(context).apply {
        id = View.generateViewId()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(AndroidColor.parseColor("#7E8A97"))
        setPadding(dp(8), 0, 0, 0)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    badgeRow.addView(adBadge)
    badgeRow.addView(sponsoredLabel)
    badgeRow.addView(advertiserView)
    root.addView(badgeRow)

    // Middle content row: App Icon + Headline + Body
    val contentRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(10)
        layoutParams = lp
    }

    val iconView = ImageView(context).apply {
        id = View.generateViewId()
        scaleType = ImageView.ScaleType.CENTER_CROP
        val lp = LinearLayout.LayoutParams(dp(44), dp(44))
        lp.marginEnd = dp(12)
        layoutParams = lp
    }

    val textCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    val headlineView = TextView(context).apply {
        id = View.generateViewId()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#F0EEE8"))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    val bodyView = TextView(context).apply {
        id = View.generateViewId()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(AndroidColor.parseColor("#A5B1BE"))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(3)
        layoutParams = lp
    }

    textCol.addView(headlineView)
    textCol.addView(bodyView)
    contentRow.addView(iconView)
    contentRow.addView(textCol)
    root.addView(contentRow)

    // Call to Action Button
    val ctaButton = Button(context).apply {
        id = View.generateViewId()
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#101317"))
        background = GradientDrawable().apply {
            setColor(AndroidColor.parseColor("#F5AD27"))
            cornerRadius = dp(10).toFloat()
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(42),
        )
        lp.topMargin = dp(10)
        layoutParams = lp
    }
    root.addView(ctaButton)

    nativeAdView.addView(root)
    nativeAdView.headlineView = headlineView
    nativeAdView.bodyView = bodyView
    nativeAdView.iconView = iconView
    nativeAdView.advertiserView = advertiserView
    nativeAdView.callToActionView = ctaButton

    return nativeAdView
}

private fun bindNativeAdAssets(adView: NativeAdView, nativeAd: NativeAd) {
    (adView.headlineView as? TextView)?.text = nativeAd.headline.orEmpty()

    val bodyText = nativeAd.body
    (adView.bodyView as? TextView)?.apply {
        if (bodyText.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = bodyText
        }
    }

    val advertiser = nativeAd.advertiser
    (adView.advertiserView as? TextView)?.apply {
        if (advertiser.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = "• $advertiser"
        }
    }

    val iconDrawable = nativeAd.icon?.drawable
    (adView.iconView as? ImageView)?.apply {
        if (iconDrawable != null) {
            visibility = View.VISIBLE
            setImageDrawable(iconDrawable)
        } else {
            visibility = View.GONE
        }
    }

    val cta = nativeAd.callToAction
    (adView.callToActionView as? Button)?.apply {
        if (cta.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = cta
        }
    }

    adView.setNativeAd(nativeAd)
}
