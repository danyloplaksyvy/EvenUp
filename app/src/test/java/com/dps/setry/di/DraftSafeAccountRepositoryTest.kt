package com.dps.setry.di

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftSafeAccountRepositoryTest {
    @Test
    fun `account switch converts linked draft participants before returning new owner`() = runBlocking {
        val delegate = FakeAccountRepository(ready("owner-a"))
        val drafts = FakeDraftRepository(linkedDraft())
        val repository = DraftSafeAccountRepository(
            delegate = delegate,
            draftRepository = drafts,
            convertLinkedParticipants = object : ConvertLinkedParticipantsToGuestsUseCase {
                override fun invoke(
                    participants: List<Participant>,
                    participantIds: Set<ParticipantId>,
                ) = participants.map { participant ->
                    if (participant.id in participantIds) {
                        participant.copy(
                            linkedUserId = null,
                            source = ParticipantSource.REGISTERED_GUEST,
                        )
                    } else {
                        participant
                    }
                }
            },
        )

        repository.resolve()
        delegate.session.value = ready("owner-b")
        val result = repository.resolve()

        assertEquals("owner-b", (result as AccountSessionState.Ready).account.id.value)
        val converted = requireNotNull(drafts.draft).participants.single()
        assertNull(converted.linkedUserId)
        assertEquals(ParticipantSource.REGISTERED_GUEST, converted.source)
        assertEquals("Friend snapshot", converted.displayNameSnapshot)
        assertEquals(ParticipantId("friend"), drafts.draft?.payerId)
    }

    private fun ready(ownerId: String) = AccountSessionState.Ready(
        Account(
            id = AccountId(ownerId),
            state = AccountState.Active,
            profile = null,
        ),
    )

    private fun linkedDraft() = ExpenseDraft(
        id = ExpenseDraftId("draft"),
        receipt = Receipt(
            merchantName = "Cafe",
            currencyCode = CurrencyCode("USD"),
            items = emptyList(),
            fees = emptyList(),
            total = MoneyMinor(0),
        ),
        participants = listOf(
            Participant(
                id = ParticipantId("friend"),
                displayNameSnapshot = "Friend snapshot",
                creationOrder = 0,
                linkedUserId = UserId("friend-user"),
                source = ParticipantSource.FRIEND,
            ),
        ),
        payerId = ParticipantId("friend"),
        itemAssignments = emptyList(),
        feeAllocations = emptyList(),
    )
}

private class FakeAccountRepository(initial: AccountSessionState) : AccountRepository {
    val session = MutableStateFlow(initial)

    override fun observeSession(): Flow<AccountSessionState> = session
    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = session.value
    override suspend fun activate(command: ActivateAccountCommand): AccountSessionState = session.value
    override suspend fun requestDeletion(): AccountSessionState = session.value
    override suspend fun cancelDeletion(): AccountSessionState = session.value
    override suspend fun lock() { session.value = AccountSessionState.SignedOut }
}

private class FakeDraftRepository(var draft: ExpenseDraft?) : ExpenseDraftRepository {
    override suspend fun getDraft(): ExpenseDraft? = draft
    override suspend fun saveDraft(draft: ExpenseDraft) { this.draft = draft }
    override suspend fun clearDraft() { draft = null }
}
