package com.dps.setry.core.billing.impl

import android.app.Activity
import com.dps.setry.core.billing.api.ProOffersResult
import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.billing.api.PurchaseOutcome

/** Used when a build has no store set up: PRO can't be bought, only granted on the server. */
class NotOnSaleProStore : ProStore {
    override suspend fun identify(userId: String?) = Unit

    override suspend fun offers(): ProOffersResult = ProOffersResult.NotOnSale

    override suspend fun purchase(activity: Activity, plan: ProPlan): PurchaseOutcome = PurchaseOutcome.NotOnSale

    override suspend fun restore(): PurchaseOutcome = PurchaseOutcome.NotOnSale
}
