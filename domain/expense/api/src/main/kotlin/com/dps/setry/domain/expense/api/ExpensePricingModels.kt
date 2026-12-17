package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor

data class ExpenseBaseAllocation(
    val mode: ExpenseBaseAllocationMode,
    val shares: List<ExpenseBaseParticipantShare>,
)

enum class ExpenseBaseAllocationMode {
    Equal,
}

data class ExpenseBaseParticipantShare(
    val participantId: ParticipantId,
    val amount: MoneyMinor,
)
