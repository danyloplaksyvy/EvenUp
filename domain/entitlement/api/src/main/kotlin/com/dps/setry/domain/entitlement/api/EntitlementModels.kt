package com.dps.setry.domain.entitlement.api

/**
 * What the signed-in person may use (Redesign v2 Phase 7), as `GET /v2/entitlements` reports it.
 * The app uses it only to decide what to show; the Worker checks again on every paid call.
 */
data class Entitlements(
    /** False until PRO launches: then nothing is limited. */
    val gatingEnabled: Boolean,
    val pro: ProStatus,
    val scanAllowed: Boolean,
    val describe: DescribeAllowance,
)

data class ProStatus(
    val active: Boolean,
    val source: ProSource?,
    val productId: String?,
    /** Null when PRO has no end date (or there is no PRO). */
    val expiresAtEpochMillis: Long?,
) {
    companion object {
        val None = ProStatus(active = false, source = null, productId = null, expiresAtEpochMillis = null)
    }
}

enum class ProSource { Manual, RevenueCat }

/** Free Describe it sessions this UTC calendar month. */
data class DescribeAllowance(
    val freePerMonth: Int,
    val usedThisMonth: Int,
    /** Null when there is no limit (PRO, or gating off). */
    val remaining: Int?,
    /** When the free uses come back: the start of next month, UTC. */
    val resetsAtEpochMillis: Long,
)

/** What PRO unlocks. Everything else in Split Pay is free. */
enum class PaidFeature { ReceiptScan, DescribeIt, DarkTheme }

sealed interface FeatureAccess {
    /** No limit: PRO, gating off, or not known yet (the Worker still decides). */
    data object Unlimited : FeatureAccess

    /** Free, with [remaining] uses left this month (at least 1). */
    data class FreeUsesLeft(val remaining: Int, val resetsAtEpochMillis: Long) : FeatureAccess

    /** Open the PRO screen instead. */
    data class NeedsPro(val feature: PaidFeature) : FeatureAccess
}

sealed interface EntitlementFailure {
    data object Offline : EntitlementFailure
    data object AuthenticationRequired : EntitlementFailure
    data object Unavailable : EntitlementFailure
    data object Unknown : EntitlementFailure
}

sealed interface EntitlementResult<out T> {
    data class Success<T>(val value: T) : EntitlementResult<T>
    data class Failure(val reason: EntitlementFailure) : EntitlementResult<Nothing>
}

/** Decides whether a paid feature can be used now, or should open the PRO screen. */
interface ResolveFeatureAccessUseCase {
    /** [entitlements] null means not loaded yet (signed out, offline): nothing is blocked in the app. */
    operator fun invoke(entitlements: Entitlements?, feature: PaidFeature): FeatureAccess
}
