package com.dps.setry.domain.expense.api

import com.dps.setry.domain.receipt.api.MoneyMinor

enum class SavedExpenseRole { OWNER, PARTICIPANT }

data class SavedExpense(
    val expenseId: ExpenseId,
    val createdAtEpochMillis: Long,
    val role: SavedExpenseRole,
    val snapshot: SavedExpenseSnapshot,
)

data class SavedExpenseSnapshot(
    val title: String,
    val transactionDate: String?,
    val currency: String,
    val total: MoneyMinor,
    val payerParticipantId: String,
    val participants: List<SavedExpenseParticipant>,
    val items: List<SavedExpenseLine>,
    val descriptiveItems: List<SavedExpenseDescription>,
    val baseShares: List<SavedExpenseShare>,
    val fees: List<SavedExpenseLine>,
    val participantSummaries: List<SavedParticipantSummary>,
    val settlements: List<SavedSettlement>,
)

data class SavedExpenseParticipant(val id: String, val displayName: String)
data class SavedExpenseDescription(val id: String, val label: String, val quantity: Int?)
data class SavedExpenseLine(
    val id: String,
    val label: String,
    val amount: MoneyMinor,
    val allocationMode: String?,
    val shares: List<SavedExpenseShare>,
)
data class SavedExpenseShare(val participantId: String, val amount: MoneyMinor)
data class SavedParticipantSummary(
    val participantId: String,
    val baseShare: MoneyMinor,
    val itemTotal: MoneyMinor,
    val feeTotal: MoneyMinor,
    val discountCredit: MoneyMinor,
    val totalShare: MoneyMinor,
    val paid: MoneyMinor,
    val netBalance: MoneyMinor,
)
data class SavedSettlement(val fromParticipantId: String, val toParticipantId: String, val amount: MoneyMinor)
