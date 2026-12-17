package com.dps.setry.data.expense.api

import com.dps.setry.data.sharing.api.SavedShareLink
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.FinalizedExpensePayload
import com.dps.setry.domain.expense.api.SavedExpense
import com.dps.setry.domain.participant.api.ParticipantId

interface ExpenseRepository {
    suspend fun saveFinalizedExpense(payload: FinalizedExpensePayload): SavedShareLink

    suspend fun saveFinalizedExpense(
        payload: FinalizedExpensePayload,
        target: ExpenseSaveTarget,
    ): ExpenseSaveResult

    suspend fun getExpense(expenseId: String): SavedExpense
}

enum class ExpenseSaveTarget {
    AnonymousV1,
    AuthenticatedV2,
}

sealed interface ExpenseSaveResult {
    data class Saved(val share: SavedShareLink) : ExpenseSaveResult

    data class InvalidLinkedParticipants(
        val participantIds: Set<ParticipantId>,
    ) : ExpenseSaveResult
}

interface ExpenseDraftRepository {
    suspend fun getDraft(): ExpenseDraft?

    suspend fun saveDraft(draft: ExpenseDraft)

    suspend fun clearDraft()
}

class ExpenseDataException(
    message: String,
    val reason: ExpenseDataFailureReason = ExpenseDataFailureReason.Unknown,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

enum class ExpenseDataFailureReason {
    Connection,
    Timeout,
    Rejected,
    Unknown,
}
