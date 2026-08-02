package com.dps.setry.feature.expenseflow.impl.feesallocation

import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.ReceiptFee
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeesAllocationRoutingTest {
    @Test
    fun `no fees skips fees allocation`() {
        assertFalse(shouldShowFeesAllocation(feesAllocationDraft(fees = emptyList())))
    }

    @Test
    fun `all zero fees skips fees allocation`() {
        assertFalse(shouldShowFeesAllocation(feesAllocationDraft(fees = listOf(fee(amount = 0)))))
    }

    @Test
    fun `positive fee shows fees allocation`() {
        assertTrue(shouldShowFeesAllocation(feesAllocationDraft(fees = listOf(fee(amount = 1)))))
    }

    @Test
    fun `discount only receipt skips fees allocation`() {
        assertFalse(
            shouldShowFeesAllocation(
                feesAllocationDraft(
                    fees = listOf(
                        ReceiptFee(FeeId("discount"), FeeType.Discount, "Promo", MoneyMinor(-100)),
                    ),
                ),
            ),
        )
    }

    private fun fee(amount: Long) = feesAllocationFee(amount = MoneyMinor(amount))
}
