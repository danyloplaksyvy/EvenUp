package com.dps.evenup.domain.account.api

enum class ProtectedAuthActionType {
    SubmitAiDescription,
    SubmitAiClarification,
    OpenReceiptScan,
}

enum class PendingActionState {
    Pending,
    Executing,
    RetryRequired,
    Consumed,
    Cancelled,
}

data class PendingAuthAction(
    val id: String,
    val type: ProtectedAuthActionType,
    val reference: String?,
    val createdAtEpochMillis: Long,
    val state: PendingActionState,
)

sealed interface ProtectedActionDecision {
    data object Allowed : ProtectedActionDecision
    data class AuthenticationRequired(val action: PendingAuthAction) : ProtectedActionDecision
}
