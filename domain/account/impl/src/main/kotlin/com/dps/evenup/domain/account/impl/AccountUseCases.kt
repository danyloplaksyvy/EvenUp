package com.dps.evenup.domain.account.impl

import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.domain.account.api.IdentitySession
import com.dps.evenup.domain.account.api.PendingActionState
import com.dps.evenup.domain.account.api.PendingAuthAction
import com.dps.evenup.domain.account.api.ProtectedActionDecision
import com.dps.evenup.domain.account.api.RequireAuthenticationUseCase
import com.dps.evenup.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.api.SignOutUseCase

class DefaultRequireAuthenticationUseCase(
    private val identitySession: IdentitySession,
    private val pendingActions: PendingAuthActionRepository,
) : RequireAuthenticationUseCase {
    override suspend fun require(action: PendingAuthAction): ProtectedActionDecision {
        if (identitySession.hasIdentity()) return ProtectedActionDecision.Allowed
        pendingActions.replace(action)
        return ProtectedActionDecision.AuthenticationRequired(action)
    }
}

class DefaultResumePendingAuthActionUseCase(
    private val repository: PendingAuthActionRepository,
) : ResumePendingAuthActionUseCase {
    override suspend fun claim(actionId: String): PendingAuthAction? = repository.claim(actionId)

    override suspend fun retry(actionId: String): PendingAuthAction? = repository.retry(actionId)

    override suspend fun complete(actionId: String) {
        val current = repository.get() ?: return
        if (current.id == actionId) {
            repository.update(current.copy(state = PendingActionState.Consumed))
            repository.clear()
        }
    }

    override suspend fun markRetryRequired(actionId: String) {
        val current = repository.get() ?: return
        if (current.id == actionId) {
            repository.update(current.copy(state = PendingActionState.RetryRequired))
        }
    }
}

class DefaultSignOutUseCase(
    private val identitySession: IdentitySession,
    private val pendingActions: PendingAuthActionRepository,
) : SignOutUseCase {
    override suspend fun signOut() {
        pendingActions.clear()
        identitySession.signOut()
    }
}
