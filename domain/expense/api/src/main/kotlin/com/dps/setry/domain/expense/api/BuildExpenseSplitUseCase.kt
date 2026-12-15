package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptItemId

/**
 * Turns a choice on the v2 Split screen into item assignments, fee allocations and each
 * person's total, with the checks that block Save.
 *
 * Amounts and Percentages need a receipt with exactly one priced line (a typed total).
 * Fees, tax, tips and discounts follow [ExpenseSplitRequest.feeMode].
 */
interface BuildExpenseSplitUseCase {
    fun build(request: ExpenseSplitRequest): ExpenseSplitResult
}

data class ExpenseSplitRequest(
    val receipt: Receipt,
    /** Everyone on the expense, in the order the screen shows them. */
    val participants: List<Participant>,
    val payerId: ParticipantId,
    val method: ExpenseSplitMethod,
    val feeMode: FeeSplitMode = FeeSplitMode.ByItems,
)

sealed interface ExpenseSplitMethod {
    /** Every priced line is shared equally by [participantIds]. */
    data class Equal(val participantIds: Set<ParticipantId>) : ExpenseSplitMethod

    data class Amounts(val amounts: Map<ParticipantId, MoneyMinor>) : ExpenseSplitMethod

    data class Percentages(val percentages: Map<ParticipantId, PercentageBasisPoints>) : ExpenseSplitMethod

    /** Each line is shared equally by the people picked for it; a line with nobody is unassigned. */
    data class Items(val assignees: Map<ReceiptItemId, Set<ParticipantId>>) : ExpenseSplitMethod
}

enum class FeeSplitMode {
    /** By what each person ordered (proportional to their item shares). */
    ByItems,

    /** Equally between the people who have a share of the items. */
    Equal,
}

data class ExpenseSplitResult(
    val itemAssignments: List<ItemAssignment>,
    val feeAllocations: List<FeeAllocation>,
    /** Each person's share including fees, in request order; zero for people left out. */
    val totals: List<ParticipantSplitTotal>,
    /** Item money nobody has yet: the typed total minus the amounts, or unassigned lines. */
    val leftToAssign: MoneyMinor,
    /** 10000 minus the assigned basis points in Percentages mode; null otherwise. */
    val leftBasisPoints: Int?,
    val unassignedItemIds: Set<ReceiptItemId>,
    val errors: Set<ExpenseSplitError>,
) {
    val isValid: Boolean = errors.isEmpty()
}

data class ParticipantSplitTotal(
    val participantId: ParticipantId,
    val amount: MoneyMinor,
)

enum class ExpenseSplitError {
    NoPricedItems,
    NeedsSingleLine,
    NobodyIncluded,
    UnknownParticipant,
    NegativeAmount,
    AmountsDoNotMatchTotal,
    PercentagesDoNotAddUp,
    UnassignedItems,
}
