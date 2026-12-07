package com.dps.setry.feature.expenseflow.impl.navigation

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.account.api.PendingAuthAction
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expenseinput.api.AiExpenseSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseFlowCloseViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `empty flow dismisses immediately`() = runTest(dispatcher.scheduler) {
        val fixture = fixture()
        val effect = async { fixture.model.effects.first() }

        fixture.model.requestClose()
        runCurrent()

        assertEquals(ExpenseFlowCloseEffect.DISMISS, effect.await())
        assertFalse(fixture.model.showConfirmation.value)
    }

    @Test
    fun `meaningful AI input asks before discarding and cancel preserves it`() =
        runTest(dispatcher.scheduler) {
            val fixture = fixture(AiExpenseSession("session", description = "Dinner with Alex"))

            fixture.model.requestClose()
            runCurrent()
            assertTrue(fixture.model.showConfirmation.value)

            fixture.model.cancelClose()
            assertFalse(fixture.model.showConfirmation.value)
            assertEquals("Dinner with Alex", fixture.ai.sessionValue.value?.description)
        }

    @Test
    fun `confirm clears every expense handoff before dismissing`() = runTest(dispatcher.scheduler) {
        val fixture = fixture(AiExpenseSession("session", description = "Dinner"))
        val effect = async { fixture.model.effects.first() }

        fixture.model.requestClose()
        runCurrent()
        fixture.model.confirmClose()
        runCurrent()

        assertEquals(ExpenseFlowCloseEffect.DISMISS, effect.await())
        assertEquals(1, fixture.draft.clearCount)
        assertEquals(null, fixture.ai.sessionValue.value)
        assertEquals(1, fixture.auth.clearCount)
        assertEquals(1, fixture.friend.clearCount)
    }

    private fun fixture(session: AiExpenseSession? = null): Fixture {
        val draft = FakeDraftRepository()
        val ai = FakeAiRepository(session)
        val auth = FakePendingAuth()
        val friend = FakePendingFriend()
        return Fixture(
            model = ExpenseFlowCloseViewModel(draft, ai, auth, friend),
            draft = draft,
            ai = ai,
            auth = auth,
            friend = friend,
        )
    }

    private data class Fixture(
        val model: ExpenseFlowCloseViewModel,
        val draft: FakeDraftRepository,
        val ai: FakeAiRepository,
        val auth: FakePendingAuth,
        val friend: FakePendingFriend,
    )

    private class FakeDraftRepository : ExpenseDraftRepository {
        var value: ExpenseDraft? = null
        var clearCount = 0
        override suspend fun getDraft(): ExpenseDraft? = value
        override suspend fun saveDraft(draft: ExpenseDraft) { value = draft }
        override suspend fun clearDraft() { value = null; clearCount++ }
    }

    private class FakeAiRepository(initial: AiExpenseSession?) : AiExpenseSessionRepository {
        val sessionValue = MutableStateFlow(initial)
        override val session: Flow<AiExpenseSession?> = sessionValue
        override suspend fun getSession(): AiExpenseSession? = sessionValue.value
        override suspend fun saveSession(session: AiExpenseSession) { sessionValue.value = session }
        override suspend fun clearSession() { sessionValue.value = null }
    }

    private class FakePendingAuth : PendingAuthActionRepository {
        private val value = MutableStateFlow<PendingAuthAction?>(null)
        var clearCount = 0
        override fun observe(): Flow<PendingAuthAction?> = value
        override suspend fun get(): PendingAuthAction? = value.value
        override suspend fun replace(action: PendingAuthAction) { value.value = action }
        override suspend fun claim(actionId: String): PendingAuthAction? = value.value
        override suspend fun retry(actionId: String): PendingAuthAction? = value.value
        override suspend fun update(action: PendingAuthAction) { value.value = action }
        override suspend fun clear() { value.value = null; clearCount++ }
    }

    private class FakePendingFriend : PendingExpenseFriendSelection {
        private var value: UserId? = null
        var clearCount = 0
        override suspend fun select(userId: UserId) { value = userId }
        override suspend fun consume(): UserId? = value.also { value = null }
        override suspend fun clear() { value = null; clearCount++ }
    }
}
