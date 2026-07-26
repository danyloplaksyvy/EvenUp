package com.dps.evenup.domain.account.api

interface IdentitySession {
    fun hasIdentity(): Boolean
    suspend fun signOut()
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
