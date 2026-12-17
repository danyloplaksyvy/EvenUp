package com.dps.setry.domain.expense.api

import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.ReceiptItemId

data class ItemAssignment(
    val receiptItemId: ReceiptItemId,
    val mode: ItemAssignmentMode,
    val shares: List<ItemParticipantShare>,
)

data class ItemParticipantShare(
    val participantId: ParticipantId,
    val amount: MoneyMinor,
    val quantity: Quantity? = null,
    val percentage: PercentageBasisPoints? = null,
)

enum class ItemAssignmentMode {
    Full,
    ByUnits,
    SharedEqual,
    CustomAmount,
    Percentage,
}
