package com.dps.setry.core.billing.api

import android.app.Activity

/** The ways to buy PRO (Redesign v2 Phase 7). Prices always come from Google Play, never from code. */
enum class ProPlan { Yearly, Monthly, TripPass }

/** One plan as Google Play sells it in the person's country. */
data class ProOffer(
    val plan: ProPlan,
    /** Play's formatted price, for example "$29.99". */
    val formattedPrice: String,
    /** The price in millionths of the currency unit (Play's micros), for per-week figures. */
    val priceMicros: Long,
    val currencyCode: String,
    /** Free days before the first charge, or null without a trial. */
    val freeTrialDays: Int?,
)

sealed interface ProOffersResult {
    data class Available(val offers: List<ProOffer>) : ProOffersResult

    /** Nothing can be bought in this build yet. */
    data object NotOnSale : ProOffersResult

    data object Offline : ProOffersResult
    data object Failed : ProOffersResult
}

sealed interface PurchaseOutcome {
    /** Bought or restored; the Worker hears about it from the store shortly after. */
    data object Purchased : PurchaseOutcome

    /** Waiting for payment (for example cash at a shop); PRO starts when it clears. */
    data object Pending : PurchaseOutcome

    data object Cancelled : PurchaseOutcome

    /** Restore found nothing to restore. */
    data object NothingToRestore : PurchaseOutcome

    data object NotOnSale : PurchaseOutcome
    data object Offline : PurchaseOutcome
    data object Failed : PurchaseOutcome
}

/** Buys and restores PRO through Google Play. The Worker, not this, decides who has PRO. */
interface ProStore {
    /** Links purchases to the signed-in Split Pay user ID, or forgets the user on sign-out. */
    suspend fun identify(userId: String?)

    suspend fun offers(): ProOffersResult

    suspend fun purchase(activity: Activity, plan: ProPlan): PurchaseOutcome

    suspend fun restore(): PurchaseOutcome
}
