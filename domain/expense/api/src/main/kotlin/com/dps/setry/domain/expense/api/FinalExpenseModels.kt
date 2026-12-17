package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.Receipt

data class ExpenseDraft(
    val id: ExpenseDraftId,
    val receipt: Receipt,
    val participants: List<Participant>,
    val payerId: ParticipantId,
    val itemAssignments: List<ItemAssignment>,
    val feeAllocations: List<FeeAllocation>,
    val baseAllocation: ExpenseBaseAllocation? = null,
)

data class FinalizedExpensePayload(
    val draftId: ExpenseDraftId,
    val receipt: Receipt,
    val participants: List<Participant>,
    val payerId: ParticipantId,
    val itemAssignments: List<ItemAssignment>,
    val feeAllocations: List<FeeAllocation>,
    val summary: ExpenseSummary,
    val guestPasscode: String? = null,
    val baseAllocation: ExpenseBaseAllocation? = null,
    /** The group the expense belongs to; signed-in saves only. */
    val groupId: String? = null,
)
