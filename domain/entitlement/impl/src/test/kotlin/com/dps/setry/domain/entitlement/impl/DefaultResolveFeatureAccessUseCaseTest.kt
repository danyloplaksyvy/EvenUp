package com.dps.setry.domain.entitlement.impl

import com.dps.setry.domain.entitlement.api.DescribeAllowance
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.domain.entitlement.api.ProStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultResolveFeatureAccessUseCaseTest {
    private val resolve = DefaultResolveFeatureAccessUseCase()
    private val resetsAt = 1_798_761_600_000L

    private fun free(remaining: Int?, gating: Boolean = true) = Entitlements(
        gatingEnabled = gating,
        pro = ProStatus.None,
        scanAllowed = !gating,
        describe = DescribeAllowance(freePerMonth = 5, usedThisMonth = 5 - (remaining ?: 0), remaining = remaining, resetsAtEpochMillis = resetsAt),
    )

    private val pro = free(remaining = null).copy(
        pro = ProStatus(active = true, source = ProSource.Manual, productId = null, expiresAtEpochMillis = null),
        scanAllowed = true,
    )

    @Test
    fun `nothing is blocked before entitlements load`() {
        PaidFeature.entries.forEach { assertEquals(FeatureAccess.Unlimited, resolve(null, it)) }
    }

    @Test
    fun `nothing is blocked while gating is off`() {
        PaidFeature.entries.forEach { assertEquals(FeatureAccess.Unlimited, resolve(free(remaining = null, gating = false), it)) }
    }

    @Test
    fun `PRO unlocks every paid feature`() {
        PaidFeature.entries.forEach { assertEquals(FeatureAccess.Unlimited, resolve(pro, it)) }
    }

    @Test
    fun `free accounts need PRO for receipt scan and the dark theme`() {
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.ReceiptScan), resolve(free(remaining = 3), PaidFeature.ReceiptScan))
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.DarkTheme), resolve(free(remaining = 3), PaidFeature.DarkTheme))
    }

    @Test
    fun `free accounts use Describe it until the month's uses run out`() {
        assertEquals(FeatureAccess.FreeUsesLeft(3, resetsAt), resolve(free(remaining = 3), PaidFeature.DescribeIt))
        assertEquals(FeatureAccess.FreeUsesLeft(1, resetsAt), resolve(free(remaining = 1), PaidFeature.DescribeIt))
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.DescribeIt), resolve(free(remaining = 0), PaidFeature.DescribeIt))
    }

    @Test
    fun `an expired PRO counts as free`() {
        val expired = pro.copy(pro = pro.pro.copy(active = false), scanAllowed = false, describe = free(remaining = 0).describe)
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.ReceiptScan), resolve(expired, PaidFeature.ReceiptScan))
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.DescribeIt), resolve(expired, PaidFeature.DescribeIt))
    }
}
