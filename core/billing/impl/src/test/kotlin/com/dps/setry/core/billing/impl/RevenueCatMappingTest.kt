package com.dps.setry.core.billing.impl

import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.billing.api.PurchaseOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevenueCatMappingTest {
    @Test
    fun `packages map to plans and others are left out`() {
        assertEquals(ProPlan.Yearly, planFor("ANNUAL", "pro_yearly:yearly", "pro_trip_pass"))
        assertEquals(ProPlan.Monthly, planFor("MONTHLY", "pro_monthly:monthly", "pro_trip_pass"))
        assertEquals(ProPlan.TripPass, planFor("CUSTOM", "pro_trip_pass", "pro_trip_pass"))
        assertEquals(ProPlan.TripPass, planFor("LIFETIME", "pro_trip_pass", "pro_trip_pass"))
        assertNull("no Weekly plan", planFor("WEEKLY", "pro_weekly", "pro_trip_pass"))
        assertNull(planFor("CUSTOM", "something_else", "pro_trip_pass"))
    }

    @Test
    fun `trial periods become days`() {
        assertEquals(7, trialDays(1, "WEEK"))
        assertEquals(7, trialDays(7, "DAY"))
        assertEquals(30, trialDays(1, "MONTH"))
        assertNull(trialDays(0, "DAY"))
        assertNull(trialDays(1, "UNKNOWN"))
    }

    @Test
    fun `store errors become outcomes the PRO screen can explain`() {
        assertEquals(PurchaseOutcome.Cancelled, outcomeFor("PurchaseCancelledError", userCancelled = false))
        assertEquals(PurchaseOutcome.Cancelled, outcomeFor("UnknownError", userCancelled = true))
        assertEquals(PurchaseOutcome.Pending, outcomeFor("PaymentPendingError", userCancelled = false))
        assertEquals(PurchaseOutcome.Offline, outcomeFor("NetworkError", userCancelled = false))
        assertEquals(PurchaseOutcome.Purchased, outcomeFor("ProductAlreadyPurchasedError", userCancelled = false))
        assertEquals(PurchaseOutcome.NotOnSale, outcomeFor("ConfigurationError", userCancelled = false))
        assertEquals(PurchaseOutcome.Failed, outcomeFor("StoreProblemError", userCancelled = false))
    }
}
