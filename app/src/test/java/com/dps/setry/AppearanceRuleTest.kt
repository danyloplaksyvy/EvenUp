package com.dps.setry

import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceRuleTest {
    @Test
    fun `dark shows only when chosen and PRO allows it`() {
        assertTrue(AppearanceViewModel.showDark(chosen = true, access = FeatureAccess.Unlimited))
        assertFalse(AppearanceViewModel.showDark(chosen = false, access = FeatureAccess.Unlimited))
        assertFalse(AppearanceViewModel.showDark(chosen = true, access = FeatureAccess.NeedsPro(PaidFeature.DarkTheme)))
    }
}
