package com.dps.evenup.domain.account.api

interface IdentitySession {
    fun hasIdentity(): Boolean
    suspend fun signOut()
}

interface ResolveAccountSessionUseCase {
    suspend fun resolve(forceRefresh: Boolean = false): AccountSessionState
}

interface ActivateAccountUseCase {
    suspend fun activate(command: ActivateAccountCommand): AccountSessionState
}

interface RequireRegisteredAccountUseCase {
    suspend fun require(): RegisteredAccountDecision
}

interface UpdateProfileUseCase {
    suspend fun update(command: UpdateProfileCommand): Profile
}

interface ImportGooglePhotoUseCase {
    suspend fun import(): Profile
    suspend fun remove(): Profile
}

interface RequestAccountDeletionUseCase {
    suspend fun request(): AccountSessionState
}

interface CancelAccountDeletionUseCase {
    suspend fun cancel(): AccountSessionState
}

interface RequireAuthenticationUseCase {
    suspend fun require(action: PendingAuthAction): ProtectedActionDecision
}

interface ResumePendingAuthActionUseCase {
    suspend fun claim(actionId: String): PendingAuthAction?
    suspend fun retry(actionId: String): PendingAuthAction?
    suspend fun complete(actionId: String)
    suspend fun markRetryRequired(actionId: String)
}

interface SignOutUseCase {
    suspend fun signOut()
}
