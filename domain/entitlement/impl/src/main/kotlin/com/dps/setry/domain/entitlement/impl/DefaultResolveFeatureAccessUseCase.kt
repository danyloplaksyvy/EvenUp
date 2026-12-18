package com.dps.setry.domain.entitlement.impl

import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import javax.inject.Inject

class DefaultResolveFeatureAccessUseCase @Inject constructor() : ResolveFeatureAccessUseCase {
    override fun invoke(entitlements: Entitlements?, feature: PaidFeature): FeatureAccess {
        if (entitlements == null || !entitlements.gatingEnabled || entitlements.pro.active) return FeatureAccess.Unlimited
        return when (feature) {
            PaidFeature.ReceiptScan ->
                if (entitlements.scanAllowed) FeatureAccess.Unlimited else FeatureAccess.NeedsPro(feature)
            PaidFeature.DarkTheme -> FeatureAccess.NeedsPro(feature)
            PaidFeature.DescribeIt -> {
                val remaining = entitlements.describe.remaining
                when {
                    remaining == null -> FeatureAccess.Unlimited
                    remaining > 0 -> FeatureAccess.FreeUsesLeft(remaining, entitlements.describe.resetsAtEpochMillis)
                    else -> FeatureAccess.NeedsPro(feature)
                }
            }
        }
    }
}
