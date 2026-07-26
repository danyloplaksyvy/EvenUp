package com.dps.evenup.domain.account.impl

import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.domain.account.api.IdentitySession
import com.dps.evenup.domain.account.api.PendingActionState
import com.dps.evenup.domain.account.api.PendingAuthAction
import com.dps.evenup.domain.account.api.ProtectedActionDecision
import com.dps.evenup.domain.account.api.ProtectedAuthActionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountUseCasesTest {
    @Test
    fun `signed-out protected action is persisted before authentication`() = runBlocking {
        val pending = FakePendingRepository()
        val useCase = DefaultRequireAuthenticationUseCase(
            identitySession = FakeIdentitySession(false),
            pendingActions = pending,
        )
        val action = action("action-1")

        assertTrue(useCase.require(action) is ProtectedActionDecision.AuthenticationRequired)
        assertEquals(action, pending.current)
    }

    @Test
    fun `signed-in protected action is allowed without persistence`() = runBlocking {
        val pending = FakePendingRepository()
        val useCase = DefaultRequireAuthenticationUseCase(
            identitySession = FakeIdentitySession(true),
            pendingActions = pending,
        )

        assertEquals(ProtectedActionDecision.Allowed, useCase.require(action("action-1")))
        assertEquals(null, pending.current)
    }

    @Test
    fun `sign out clears pending auth state only`() = runBlocking {
        val identity = FakeIdentitySession(true)
        val pending = FakePendingRepository().apply { current = action("action") }

        DefaultSignOutUseCase(identity, pending).signOut()

        assertTrue(identity.signedOut)
        assertEquals(null, pending.current)
    }

    private fun action(id: String) = PendingAuthAction(
        id = id,
        type = ProtectedAuthActionType.OpenReceiptScan,
        reference = "draft-remains-in-separate-store",
        createdAtEpochMillis = 1,
        state = PendingActionState.Pending,
    )
}

private class FakeIdentitySession(private val authenticated: Boolean) : IdentitySession {
    var signedOut = false
    override fun hasIdentity(): Boolean = authenticated && !signedOut
    override suspend fun signOut() {
        signedOut = true
    }
}

private class FakePendingRepository : PendingAuthActionRepository {
    var current: PendingAuthAction? = null
    override fun observe(): Flow<PendingAuthAction?> = flowOf(current)
    override suspend fun get(): PendingAuthAction? = current
    override suspend fun replace(action: PendingAuthAction) {
        current = action
    }
    override suspend fun claim(actionId: String): PendingAuthAction? =
        current?.takeIf { it.id == actionId && it.state == PendingActionState.Pending }
            ?.copy(state = PendingActionState.Executing)
            ?.also { current = it }
    override suspend fun retry(actionId: String): PendingAuthAction? =
        current?.takeIf { it.id == actionId && it.state == PendingActionState.RetryRequired }
            ?.copy(state = PendingActionState.Pending)
            ?.also { current = it }
    override suspend fun update(action: PendingAuthAction) {
        current = action
    }
    override suspend fun clear() {
        current = null
    }
}
