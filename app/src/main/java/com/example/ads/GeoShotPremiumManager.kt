package com.example.ads

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * GeoShot Premium tier definitions (prepared for future Google Play Billing integration).
 * Paid subscriptions and in-app purchases are intentionally NOT activated yet.
 */
enum class GeoShotTier {
    FREE,
    PREMIUM_MONTHLY,
    PREMIUM_YEARLY,
    PREMIUM_LIFETIME,
}

enum class BillingIntegrationStatus {
    COMING_SOON,
    READY,
}

/**
 * Represents current user entitlements, combining future Premium membership
 * with voluntary Rewarded Video Ad unlocks.
 */
data class GeoShotEntitlements(
    val tier: GeoShotTier = GeoShotTier.FREE,
    val billingStatus: BillingIntegrationStatus = BillingIntegrationStatus.COMING_SOON,
    val premiumTemplatesUnlockedUntilMs: Long = 0L,
    val bonusExportPassUntilMs: Long = 0L,
    val bonusExportCredits: Int = 0,
) {
    val isPremiumMember: Boolean
        get() = tier != GeoShotTier.FREE

    val isAdFree: Boolean
        get() = isPremiumMember

    fun hasPremiumTemplateAccess(nowMs: Long = System.currentTimeMillis()): Boolean =
        isPremiumMember || premiumTemplatesUnlockedUntilMs > nowMs

    fun hasBonusExportAccess(nowMs: Long = System.currentTimeMillis()): Boolean =
        isPremiumMember || bonusExportPassUntilMs > nowMs || bonusExportCredits > 0
}

/**
 * Planned GeoShot Premium benefits catalog for future Play Billing launch.
 */
data class PremiumPerk(
    val id: String,
    val title: String,
    val description: String,
)

object GeoShotPremiumCatalog {
    val plannedPerks: List<PremiumPerk> = listOf(
        PremiumPerk(
            id = "ad_free",
            title = "100% Ad-Free Experience",
            description = "Remove all banners, interstitials, native, and app-open ads.",
        ),
        PremiumPerk(
            id = "pro_templates",
            title = "Premium GPS Photo Templates",
            description = "Unlock executive survey cards, aviation HUDs, and custom layouts.",
        ),
        PremiumPerk(
            id = "extra_customization",
            title = "Advanced Stamp Customization",
            description = "Custom brand watermarks, typography accents, and layout density.",
        ),
        PremiumPerk(
            id = "pro_exports",
            title = "Advanced Export & Verification Reports",
            description = "Batch CSV/GPX coordinate logs and verified field metadata sheets.",
        ),
    )
}

/**
 * Future Google Play Billing adapter interface (stubbed until Play Billing is activated).
 */
interface PremiumBillingGateway {
    val isBillingActive: Boolean
    suspend fun queryActiveTier(): GeoShotTier
}

private object ComingSoonBillingGateway : PremiumBillingGateway {
    override val isBillingActive: Boolean = false
    override suspend fun queryActiveTier(): GeoShotTier = GeoShotTier.FREE
}

/**
 * Manages GeoShot Premium architecture and temporary unlocks earned through
 * voluntary Rewarded Video Ads.
 */
object GeoShotPremiumManager {
    private const val PREFS_NAME = "geoshot_premium_entitlements"
    private const val KEY_TEMPLATES_UNTIL = "rewarded_templates_until_ms"
    private const val KEY_EXPORT_PASS_UNTIL = "rewarded_export_pass_until_ms"
    private const val KEY_EXPORT_CREDITS = "rewarded_export_credits"

    const val REWARD_TEMPLATE_UNLOCK_DURATION_MS = 24L * 60L * 60L * 1000L // 24 hours
    const val REWARD_EXPORT_PASS_DURATION_MS = 24L * 60L * 60L * 1000L // 24 hours

    private val billingGateway: PremiumBillingGateway = ComingSoonBillingGateway

    private val _entitlements = MutableStateFlow(GeoShotEntitlements())
    val entitlements: StateFlow<GeoShotEntitlements> = _entitlements.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _entitlements.value = GeoShotEntitlements(
            tier = GeoShotTier.FREE,
            billingStatus = if (billingGateway.isBillingActive) {
                BillingIntegrationStatus.READY
            } else {
                BillingIntegrationStatus.COMING_SOON
            },
            premiumTemplatesUnlockedUntilMs = prefs.getLong(KEY_TEMPLATES_UNTIL, 0L),
            bonusExportPassUntilMs = prefs.getLong(KEY_EXPORT_PASS_UNTIL, 0L),
            bonusExportCredits = prefs.getInt(KEY_EXPORT_CREDITS, 0).coerceAtLeast(0),
        )
    }

    /**
     * Grants 24-hour access to bonus stamp templates after a verified Rewarded Video Ad completion.
     */
    fun grantRewardedTemplateUnlock(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val current = _entitlements.value
        val base = maxOf(nowMs, current.premiumTemplatesUnlockedUntilMs)
        val nextExpiry = base + REWARD_TEMPLATE_UNLOCK_DURATION_MS
        val updated = current.copy(premiumTemplatesUnlockedUntilMs = nextExpiry)
        _entitlements.value = updated
        persist(context, updated)
    }

    /**
     * Grants 24-hour bonus export pass + 1 credit after a verified Rewarded Video Ad completion.
     */
    fun grantRewardedBonusExportUnlock(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val current = _entitlements.value
        val base = maxOf(nowMs, current.bonusExportPassUntilMs)
        val nextExpiry = base + REWARD_EXPORT_PASS_DURATION_MS
        val updated = current.copy(
            bonusExportPassUntilMs = nextExpiry,
            bonusExportCredits = current.bonusExportCredits + 1,
        )
        _entitlements.value = updated
        persist(context, updated)
    }

    /**
     * Consumes one bonus export credit if the user doesn't have an active timed pass or Pro tier.
     */
    fun consumeBonusExportCreditIfNeeded(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val current = _entitlements.value
        if (current.isPremiumMember || current.bonusExportPassUntilMs > nowMs) return
        if (current.bonusExportCredits > 0) {
            val updated = current.copy(bonusExportCredits = current.bonusExportCredits - 1)
            _entitlements.value = updated
            persist(context, updated)
        }
    }

    private fun persist(context: Context, state: GeoShotEntitlements) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_TEMPLATES_UNTIL, state.premiumTemplatesUnlockedUntilMs)
            .putLong(KEY_EXPORT_PASS_UNTIL, state.bonusExportPassUntilMs)
            .putInt(KEY_EXPORT_CREDITS, state.bonusExportCredits)
            .apply()
    }
}
