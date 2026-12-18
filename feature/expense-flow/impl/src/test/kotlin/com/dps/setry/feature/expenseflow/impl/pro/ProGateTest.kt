package com.dps.setry.feature.expenseflow.impl.pro

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.entitlement.api.DescribeAllowance
import com.dps.setry.domain.entitlement.api.EntitlementFailure
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ProStatus
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ProGateTest {
    private val free = Entitlements(true, ProStatus.None, false, DescribeAllowance(5, 5, 0, 0L))

    /** The real rule lives in the domain; this stand-in only says what it was given. */
    private val resolve = object : ResolveFeatureAccessUseCase {
        override fun invoke(entitlements: Entitlements?, feature: PaidFeature): FeatureAccess =
            if (entitlements == null) FeatureAccess.Unlimited else FeatureAccess.NeedsPro(feature)
    }

    @Test
    fun `signed out is never blocked and asks nothing`() = runBlocking {
        val entitlements = FakeEntitlements(EntitlementResult.Success(free))
        val gate = ProGate(FakeAccounts(AccountSessionState.SignedOut), entitlements, resolve)

        assertEquals(FeatureAccess.Unlimited, gate.check(PaidFeature.ReceiptScan))
        assertEquals(FeatureAccess.Unlimited, gate.observe(PaidFeature.ReceiptScan).first())
        assertEquals(0, entitlements.refreshes)
    }

    @Test
    fun `a tap asks the Worker and uses its answer`() = runBlocking {
        val entitlements = FakeEntitlements(EntitlementResult.Success(free))
        val gate = ProGate(FakeAccounts(ready), entitlements, resolve)

        assertEquals(FeatureAccess.NeedsPro(PaidFeature.ReceiptScan), gate.check(PaidFeature.ReceiptScan))
        assertEquals(1, entitlements.refreshes)
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.DescribeIt), gate.observe(PaidFeature.DescribeIt).first())
    }

    @Test
    fun `offline falls back to the last answer, or lets the Worker decide`() = runBlocking {
        val entitlements = FakeEntitlements(EntitlementResult.Failure(EntitlementFailure.Offline))
        val gate = ProGate(FakeAccounts(ready), entitlements, resolve)

        assertEquals(FeatureAccess.Unlimited, gate.check(PaidFeature.ReceiptScan))
        entitlements.cache.value = free
        assertEquals(FeatureAccess.NeedsPro(PaidFeature.ReceiptScan), gate.check(PaidFeature.ReceiptScan))
    }

    private val ready = AccountSessionState.Ready(Account(AccountId("user-1"), AccountState.Active, profile = null))

    private class FakeAccounts(private val session: AccountSessionState) : AccountRepository {
        override fun observeSession(): Flow<AccountSessionState> = flowOf(session)
        override suspend fun resolve(forceRefresh: Boolean) = session
        override suspend fun activate(command: ActivateAccountCommand) = session
        override suspend fun requestDeletion() = session
        override suspend fun cancelDeletion() = session
        override suspend fun lock() = Unit
    }

    private class FakeEntitlements(private val answer: EntitlementResult<Entitlements>) : EntitlementRepository {
        val cache = MutableStateFlow<Entitlements?>(null)
        var refreshes = 0
        override fun observe(owner: UserId): Flow<Entitlements?> = cache
        override suspend fun refresh(owner: UserId): EntitlementResult<Entitlements> {
            refreshes += 1
            if (answer is EntitlementResult.Success) cache.value = answer.value
            return answer
        }
        override fun clear() { cache.value = null }
    }
}
