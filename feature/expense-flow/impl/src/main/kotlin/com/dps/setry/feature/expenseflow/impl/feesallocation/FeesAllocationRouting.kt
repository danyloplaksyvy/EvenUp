package com.dps.setry.feature.expenseflow.impl.feesallocation

import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.receipt.api.FeeType

internal fun shouldShowFeesAllocation(draft: ExpenseDraft?): Boolean {
    return draft?.receipt?.fees?.any { fee -> fee.type != FeeType.Discount && fee.amount.value > 0L } == true
}
