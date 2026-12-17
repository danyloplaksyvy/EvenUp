package com.dps.setry.domain.account.api

@JvmInline
value class AccountId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class ProfileVersion(val value: Long) {
    init { require(value > 0) }
}

@JvmInline
value class Username private constructor(val value: String) {
    companion object {
        private val Pattern = Regex("^[a-z][a-z0-9_]{1,22}[a-z0-9]$")

        fun parse(value: String): Username? = value.trim().lowercase()
            .takeIf { it.length in 3..24 && Pattern.matches(it) && "__" !in it }
            ?.let(::Username)
    }
}

enum class AccountState { Active, DeletionPending, Deleted }

enum class AvatarState { None, Pending, Ready, Failed }
enum class AvatarSource { None, Google }

data class ProfileAvatar(
    val state: AvatarState,
    val available: Boolean,
    val revision: Long,
    val googleSyncEnabled: Boolean = true,
    val source: AvatarSource = AvatarSource.None,
)

data class Profile(
    val ownerAccountId: AccountId,
    val username: Username,
    val displayName: String,
    val version: ProfileVersion,
    val avatar: ProfileAvatar,
    val updatedAt: String,
    /** The character the person picked, as its key (for example "CLOVER"), or null for the derived one. */
    val characterKey: String? = null,
)

data class Account(
    val id: AccountId,
    val state: AccountState,
    val profile: Profile?,
    val recoveryEndsAt: String? = null,
)

sealed interface AccountSessionState {
    data object SignedOut : AccountSessionState
    data object GoogleOnly : AccountSessionState
    data object Resolving : AccountSessionState
    data object ActivationRequired : AccountSessionState
    data class Ready(val account: Account, val fromCache: Boolean = false) : AccountSessionState
    data class Offline(val account: Account) : AccountSessionState
    data class DeletionPending(val accountId: AccountId, val recoveryEndsAt: String?) : AccountSessionState
    data class Failed(
        val reason: AccountSessionFailureReason,
        val retryable: Boolean = true,
    ) : AccountSessionState
}

/** Stable, presentation-safe reasons why an authenticated account could not be resolved. */
enum class AccountSessionFailureReason {
    AppAttestation,
    Network,
    ServiceUnavailable,
    InvalidResponse,
    Unknown,
}

enum class AccountActivationReason { Friends, Account }

data class ActivateAccountCommand(
    val displayName: String,
    val username: String,
    val importGooglePhoto: Boolean,
    val acceptedTerms: Boolean,
)

data class UpdateProfileCommand(
    val displayName: String,
    val username: String,
    val expectedVersion: ProfileVersion,
)

sealed interface RegisteredAccountDecision {
    data class Allowed(val account: Account) : RegisteredAccountDecision
    data object ActivationRequired : RegisteredAccountDecision
    data object AuthenticationRequired : RegisteredAccountDecision
    data object Unavailable : RegisteredAccountDecision
}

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
