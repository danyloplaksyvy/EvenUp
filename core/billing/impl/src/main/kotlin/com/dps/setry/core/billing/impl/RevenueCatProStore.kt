package com.dps.setry.core.billing.impl

import android.app.Activity
import android.content.Context
import com.dps.setry.core.billing.api.ProOffer
import com.dps.setry.core.billing.api.ProOffersResult
import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.billing.api.PurchaseOutcome
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PurchaseParams
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesConfiguration
import com.revenuecat.purchases.PurchasesException
import com.revenuecat.purchases.PurchasesTransactionException
import com.revenuecat.purchases.awaitLogIn
import com.revenuecat.purchases.awaitLogOut
import com.revenuecat.purchases.awaitOfferings
import com.revenuecat.purchases.awaitPurchase
import com.revenuecat.purchases.awaitRestore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Google Play purchases through RevenueCat (Phase 7e). RevenueCat tells the Worker, and the
 * Worker decides who has PRO; this only shows Play's prices and runs Play's purchase sheet.
 *
 * Purchases are linked to the Split Pay account id, so a purchase follows the account to a new
 * phone and the Worker's webhook can match it.
 */
class RevenueCatProStore(
    context: Context,
    private val apiKey: String,
    private val entitlementId: String = DEFAULT_ENTITLEMENT_ID,
    private val tripPassProductId: String = DEFAULT_TRIP_PASS_PRODUCT_ID,
) : ProStore {
    private val appContext = context.applicationContext
    private val setup = Mutex()

    private suspend fun purchases(): Purchases = setup.withLock {
        if (!Purchases.isConfigured) {
            Purchases.configure(PurchasesConfiguration.Builder(appContext, apiKey).build())
        }
        Purchases.sharedInstance
    }

    override suspend fun identify(userId: String?) {
        val purchases = purchases()
        try {
            when {
                userId != null && purchases.appUserID != userId -> purchases.awaitLogIn(userId)
                userId == null && !purchases.isAnonymous -> purchases.awaitLogOut()
            }
        } catch (_: PurchasesException) {
            // Offline: RevenueCat keeps the previous user; the next PRO visit tries again.
        }
    }

    override suspend fun offers(): ProOffersResult = try {
        val offering = purchases().awaitOfferings().current
        val offers = offering?.availablePackages.orEmpty().mapNotNull { it.toOffer() }
        if (offers.isEmpty()) ProOffersResult.NotOnSale else ProOffersResult.Available(offers)
    } catch (error: PurchasesException) {
        if (error.code == com.revenuecat.purchases.PurchasesErrorCode.NetworkError) {
            ProOffersResult.Offline
        } else {
            ProOffersResult.Failed
        }
    }

    override suspend fun purchase(activity: Activity, plan: ProPlan): PurchaseOutcome {
        val purchases = purchases()
        val pkg = try {
            purchases.awaitOfferings().current?.availablePackages.orEmpty()
                .firstOrNull { planFor(it.packageType.name, it.product.id, tripPassProductId) == plan }
        } catch (error: PurchasesException) {
            return outcomeFor(error.code.name, userCancelled = false)
        } ?: return PurchaseOutcome.NotOnSale
        return try {
            purchases.awaitPurchase(PurchaseParams.Builder(activity, pkg).build())
            PurchaseOutcome.Purchased
        } catch (error: PurchasesTransactionException) {
            outcomeFor(error.code.name, error.userCancelled)
        }
    }

    override suspend fun restore(): PurchaseOutcome = try {
        val info = purchases().awaitRestore()
        val hasPro = info.entitlements.active.containsKey(entitlementId) || info.activeSubscriptions.isNotEmpty()
        if (hasPro) PurchaseOutcome.Purchased else PurchaseOutcome.NothingToRestore
    } catch (error: PurchasesTransactionException) {
        outcomeFor(error.code.name, error.userCancelled)
    }

    private fun Package.toOffer(): ProOffer? {
        val plan = planFor(packageType.name, product.id, tripPassProductId) ?: return null
        val period = product.defaultOption?.freePhase?.billingPeriod
        return ProOffer(
            plan = plan,
            formattedPrice = product.price.formatted,
            priceMicros = product.price.amountMicros,
            currencyCode = product.price.currencyCode,
            freeTrialDays = period?.let { trialDays(it.value, it.unit.name) },
        )
    }

    companion object {
        const val DEFAULT_ENTITLEMENT_ID = "pro"
        const val DEFAULT_TRIP_PASS_PRODUCT_ID = "pro_trip_pass"
    }
}

/**
 * Which PRO plan a RevenueCat package is: the Annual and Monthly packages of the current
 * offering, and the trip pass by its Play product id. Anything else is not shown.
 */
internal fun planFor(packageType: String, productId: String, tripPassProductId: String): ProPlan? = when {
    productId == tripPassProductId || productId.substringBefore(':') == tripPassProductId -> ProPlan.TripPass
    packageType == "ANNUAL" -> ProPlan.Yearly
    packageType == "MONTHLY" -> ProPlan.Monthly
    else -> null
}

/** A free trial's length in days, from Play's billing period (for example P1W is 7). */
internal fun trialDays(value: Int, unit: String): Int? = when (unit) {
    "DAY" -> value
    "WEEK" -> value * 7
    "MONTH" -> value * 30
    "YEAR" -> value * 365
    else -> null
}?.takeIf { it > 0 }

/** What a RevenueCat error means for the person buying. */
internal fun outcomeFor(errorCode: String, userCancelled: Boolean): PurchaseOutcome = when {
    userCancelled || errorCode == "PurchaseCancelledError" -> PurchaseOutcome.Cancelled
    errorCode == "PaymentPendingError" -> PurchaseOutcome.Pending
    errorCode == "NetworkError" -> PurchaseOutcome.Offline
    // Already owned on this Play account: the purchase stands, the Worker hears about it.
    errorCode == "ProductAlreadyPurchasedError" -> PurchaseOutcome.Purchased
    errorCode == "ProductNotAvailableForPurchaseError" || errorCode == "PurchaseNotAllowedError" ||
        errorCode == "ConfigurationError" -> PurchaseOutcome.NotOnSale
    else -> PurchaseOutcome.Failed
}
