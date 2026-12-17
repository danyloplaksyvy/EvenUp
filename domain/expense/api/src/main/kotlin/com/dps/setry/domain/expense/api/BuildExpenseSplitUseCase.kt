package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptItemId

/**
 * Turns a choice on the v2 Split screen into item assignments, fee allocations and each
 * person's total, with the checks that block Save.
 *
 * Amounts and Percentages cover the whole bill. For a typed total (one priced line, no fees)
 * they become one custom-amount or percentage line. For a receipt, each person's share is
 * exactly what they were given, tax, tip and discounts included: discounts are shared in
 * proportion to those shares, and the lines are then filled person by person in screen order.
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
    /** Per-fee amounts for [FeeSplitMode.Custom]; missing people count as zero. */
    val customFees: Map<FeeId, Map<ParticipantId, MoneyMinor>> = emptyMap(),
)

sealed interface ExpenseSplitMethod {
    /** Every priced line is shared equally by [participantIds]. */
    data class Equal(val participantIds: Set<ParticipantId>) : ExpenseSplitMethod

    data class Amounts(val amounts: Map<ParticipantId, MoneyMinor>) : ExpenseSplitMethod

    data class Percentages(val percentages: Map<ParticipantId, PercentageBasisPoints>) : ExpenseSplitMethod

    /** How each line is split; a line that is missing or has nobody is unassigned. */
    data class Items(val lines: Map<ReceiptItemId, ItemSplit>) : ExpenseSplitMethod
}

/** How one receipt line is split on the Items segment. */
sealed interface ItemSplit {
    /** Shared equally by these people. */
    data class Shared(val participantIds: Set<ParticipantId>) : ItemSplit

    /** By units of a multi-unit line ("2 × Lemonade"): units must add up to the quantity. */
    data class Units(val units: Map<ParticipantId, Int>) : ItemSplit

    /** Amounts must add up to the line price. */
    data class Amounts(val amounts: Map<ParticipantId, MoneyMinor>) : ItemSplit

    /** Percentages must add up to 100%. */
    data class Percentages(val percentages: Map<ParticipantId, PercentageBasisPoints>) : ItemSplit
}

enum class FeeSplitMode {
    /** By what each person ordered (proportional to their item shares). */
    ByItems,

    /** Equally between the people who have a share of the items. */
    Equal,

    /** Amounts per fee from [ExpenseSplitRequest.customFees]. */
    Custom,
}

data class ExpenseSplitResult(
    val itemAssignments: List<ItemAssignment>,
    val feeAllocations: List<FeeAllocation>,
    /** Each person's share including fees, in request order; zero for people left out. */
    val totals: List<ParticipantSplitTotal>,
    /**
     * Money nobody has yet. Amounts and Percentages: the total minus what was given (negative
     * when over). Equal and Items: item money on lines that are not fully split.
     */
    val leftToAssign: MoneyMinor,
    /** 10000 minus the assigned basis points in Percentages mode; null otherwise. */
    val leftBasisPoints: Int?,
    val unassignedItemIds: Set<ReceiptItemId>,
    /** Lines whose own split does not add up (units, amounts or percentages). */
    val incompleteItemIds: Set<ReceiptItemId> = emptySet(),
    /** Custom fees whose amounts do not add up to the fee. */
    val incompleteFeeIds: Set<FeeId> = emptySet(),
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
    NobodyIncluded,
    UnknownParticipant,
    NegativeAmount,
    AmountsDoNotMatchTotal,
    PercentagesDoNotAddUp,
    UnassignedItems,
    ItemSplitsDoNotAddUp,
    FeesDoNotAddUp,
}
