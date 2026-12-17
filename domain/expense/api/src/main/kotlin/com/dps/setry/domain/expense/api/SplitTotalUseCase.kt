package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.ReceiptItemId

/**
 * Splits one typed total between people: equally, by amounts, or by percentages.
 *
 * The total is saved as one priced line, so the result maps to a single [ItemAssignment]
 * that the existing item validation and save path accept.
 */
interface SplitTotalUseCase {
    fun split(request: TotalSplitRequest): TotalSplitResult
}

data class TotalSplitRequest(
    val total: MoneyMinor,
    /** The people sharing the total, in the order the screen shows them. */
    val participants: List<Participant>,
    /** Gets remainder cents first when they share the total; may share nothing. */
    val payerId: ParticipantId,
    val method: TotalSplitMethod,
)

sealed interface TotalSplitMethod {
    data object Equal : TotalSplitMethod

    /** Missing people count as zero. */
    data class Amounts(val amounts: Map<ParticipantId, MoneyMinor>) : TotalSplitMethod

    /** Missing people count as zero. */
    data class Percentages(val percentages: Map<ParticipantId, PercentageBasisPoints>) : TotalSplitMethod
}

data class TotalSplitResult(
    val itemMode: ItemAssignmentMode,
    /** One share per person, in request order, zero shares included. */
    val shares: List<ItemParticipantShare>,
    /** The total minus the assigned amounts; negative when over-assigned. */
    val leftToAssign: MoneyMinor,
    /** 10000 minus the assigned basis points in Percentages mode; null otherwise. */
    val leftBasisPoints: Int?,
    val errors: Set<TotalSplitError>,
) {
    val isValid: Boolean = errors.isEmpty()

    /**
     * The assignment for the priced line, without people who take no part; null while invalid.
     * In Percentage mode a person with a percentage stays even if their amount rounds to zero,
     * so the percentages still add up to 100%.
     */
    fun toItemAssignment(receiptItemId: ReceiptItemId): ItemAssignment? {
        if (!isValid) return null
        return ItemAssignment(
            receiptItemId = receiptItemId,
            mode = itemMode,
            shares = shares.filter { share ->
                if (itemMode == ItemAssignmentMode.Percentage) {
                    (share.percentage?.value ?: 0) > 0
                } else {
                    share.amount.value > 0
                }
            },
        )
    }
}

enum class TotalSplitError {
    TotalNotPositive,
    NoParticipants,
    UnknownParticipant,
    NegativeAmount,
    AmountsDoNotMatchTotal,
    PercentagesDoNotAddUp,
}
