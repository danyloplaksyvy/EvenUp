package com.dps.setry.feature.subscription.impl

import android.app.Activity
import com.dps.setry.core.billing.api.ProOffer
import com.dps.setry.core.billing.api.ProOffersResult
import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.billing.api.PurchaseOutcome
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.entitlement.api.DescribeAllowance
import com.dps.setry.domain.entitlement.api.EntitlementFailure
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.domain.entitlement.api.ProStatus
import com.dps.setry.feature.subscription.api.ProReason
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val yearly = ProOffer(ProPlan.Yearly, "$29.99", 29_990_000, "USD", freeTrialDays = 7)
    private val monthly = ProOffer(ProPlan.Monthly, "$3.99", 3_990_000, "USD", freeTrialDays = null)
    private val trip = ProOffer(ProPlan.TripPass, "$4.99", 4_990_000, "USD", freeTrialDays = null)

    @Test
    fun `loads offers in plan order with Yearly selected`() = runTest(dispatcher) {
        val store = FakeStore(ProOffersResult.Available(listOf(trip, monthly, yearly)))
        val model = model(store = store)
        advanceUntilIdle()

        val state = model.state.value
        assertFalse(state.loading)
        assertTrue(state.signedIn)
        assertEquals(listOf(ProPlan.Yearly, ProPlan.Monthly, ProPlan.TripPass), state.offers.map { it.plan })
        assertEquals(ProPlan.Yearly, state.selected)
        assertEquals("user-1", store.identified)

        model.select(ProPlan.TripPass)
        assertEquals(trip, model.state.value.selectedOffer)
    }

    @Test
    fun `not on sale shows no plans and buying says so`() = runTest(dispatcher) {
        val model = model(store = FakeStore(ProOffersResult.NotOnSale))
        advanceUntilIdle()

        assertFalse(model.state.value.onSale)
        model.buy { PurchaseOutcome.Purchased }
        assertEquals(ProMessage.NotOnSale, model.state.value.message)
    }

    @Test
    fun `signed out can't buy`() = runTest(dispatcher) {
        val model = model(session = AccountSessionState.SignedOut, store = FakeStore(ProOffersResult.Available(listOf(yearly))))
        advanceUntilIdle()

        assertFalse(model.state.value.signedIn)
        model.buy { PurchaseOutcome.Purchased }
        assertEquals(ProMessage.SignInFirst, model.state.value.message)
    }

    @Test
    fun `a purchase waits for the Worker to confirm PRO`() = runTest(dispatcher) {
        val entitlements = FakeEntitlements(free, free, pro)
        val store = FakeStore(ProOffersResult.Available(listOf(yearly)), purchase = PurchaseOutcome.Purchased)
        val model = model(entitlements = entitlements, store = store)
        advanceUntilIdle()
        assertFalse(model.state.value.proActive)

        model.buy(store.buyer())
        advanceUntilIdle()

        assertEquals(ProPlan.Yearly, store.bought)
        assertTrue(model.state.value.proActive)
        assertEquals(ProMessage.Welcome, model.state.value.message)
        assertFalse(model.state.value.busy)
    }

    @Test
    fun `a purchase the Worker hasn't seen yet says it's on its way`() = runTest(dispatcher) {
        val entitlements = FakeEntitlements(free)
        val model = model(entitlements = entitlements, store = FakeStore(ProOffersResult.Available(listOf(yearly)), purchase = PurchaseOutcome.Purchased))
        advanceUntilIdle()

        model.buy { PurchaseOutcome.Purchased }
        advanceUntilIdle()

        assertEquals(ProMessage.Processing, model.state.value.message)
        assertFalse(model.state.value.proActive)
    }

    @Test
    fun `cancelling says nothing and other outcomes map to messages`() = runTest(dispatcher) {
        val store = FakeStore(ProOffersResult.Available(listOf(yearly)), purchase = PurchaseOutcome.Cancelled)
        val model = model(store = store)
        advanceUntilIdle()

        model.buy(store.buyer()); advanceUntilIdle()
        assertEquals(null, model.state.value.message)
        store.purchase = PurchaseOutcome.Pending
        model.buy(store.buyer()); advanceUntilIdle()
        assertEquals(ProMessage.Pending, model.state.value.message)
        store.restoreOutcome = PurchaseOutcome.NothingToRestore
        model.restore(); advanceUntilIdle()
        assertEquals(ProMessage.NothingToRestore, model.state.value.message)
    }

    @Test
    fun `PRO from the Worker shows as active and the Describe it allowance is kept`() = runTest(dispatcher) {
        val model = model(reason = ProReason.DescribeLimit, entitlements = FakeEntitlements(pro))
        advanceUntilIdle()

        assertTrue(model.state.value.proActive)
        assertEquals(ProSource.Manual, model.state.value.proSource)
        assertEquals(5, model.state.value.freeDescribesPerMonth)
        assertEquals(ProReason.DescribeLimit, model.state.value.reason)
    }

    @Test
    fun `the yearly price per week rounds half even in the currency's minor unit`() {
        assertEquals("$0.58", weeklyPrice(yearly, Locale.US))
        assertEquals("$1.54", weeklyPrice(yearly.copy(priceMicros = 80_000_000), Locale.US))
        assertEquals("¥58", weeklyPrice(yearly.copy(priceMicros = 3_000_000_000, currencyCode = "JPY"), Locale.US))
        assertEquals(null, weeklyPrice(yearly.copy(currencyCode = "???")))
    }

    private fun model(
        reason: ProReason = ProReason.Browse,
        session: AccountSessionState = ready,
        entitlements: FakeEntitlements = FakeEntitlements(free),
        store: FakeStore = FakeStore(ProOffersResult.Available(listOf(yearly))),
    ) = ProViewModel(reason, FakeAccounts(session), entitlements, store, confirmAttempts = 3, confirmDelayMillis = 10)

    private fun FakeStore.buyer(): suspend (ProPlan) -> PurchaseOutcome = { plan ->
        bought = plan
        purchase
    }

    private val describe = DescribeAllowance(5, 0, 5, 0L)
    private val free = Entitlements(true, ProStatus.None, false, describe)
    private val pro = free.copy(pro = ProStatus(true, ProSource.Manual, null, null), scanAllowed = true)

    private val ready: AccountSessionState = AccountSessionState.Ready(
        com.dps.setry.domain.account.api.Account(
            id = com.dps.setry.domain.account.api.AccountId("user-1"),
            state = com.dps.setry.domain.account.api.AccountState.Active,
            profile = null,
        ),
    )

    private class FakeAccounts(private val session: AccountSessionState) : AccountRepository {
        override fun observeSession(): Flow<AccountSessionState> = flowOf(session)
        override suspend fun resolve(forceRefresh: Boolean) = session
        override suspend fun activate(command: ActivateAccountCommand) = session
        override suspend fun requestDeletion() = session
        override suspend fun cancelDeletion() = session
        override suspend fun lock() = Unit
    }

    private class FakeEntitlements(vararg answers: Entitlements) : EntitlementRepository {
        private val queue = ArrayDeque(answers.toList())
        private val cache = MutableStateFlow<Entitlements?>(null)
        override fun observe(owner: UserId): Flow<Entitlements?> = cache.map { it }
        override suspend fun refresh(owner: UserId): EntitlementResult<Entitlements> {
            val next = if (queue.size > 1) queue.removeFirst() else queue.firstOrNull()
                ?: return EntitlementResult.Failure(EntitlementFailure.Unknown)
            cache.value = next
            return EntitlementResult.Success(next)
        }
        override fun clear() { cache.value = null }
    }

    private class FakeStore(
        private val offers: ProOffersResult,
        var purchase: PurchaseOutcome = PurchaseOutcome.Cancelled,
        var restoreOutcome: PurchaseOutcome = PurchaseOutcome.NothingToRestore,
    ) : ProStore {
        var identified: String? = null
        var bought: ProPlan? = null
        override suspend fun identify(userId: String?) { identified = userId }
        override suspend fun offers() = offers
        override suspend fun purchase(activity: Activity, plan: ProPlan): PurchaseOutcome {
            bought = plan
            return purchase
        }
        override suspend fun restore() = restoreOutcome
    }
}
