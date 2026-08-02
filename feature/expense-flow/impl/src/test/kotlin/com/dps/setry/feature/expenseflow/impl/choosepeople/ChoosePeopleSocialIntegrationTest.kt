package com.dps.setry.feature.expenseflow.impl.choosepeople

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.AvatarState
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileAvatar
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.expense.api.ExpenseBaseAllocation
import com.dps.setry.domain.expense.api.ExpenseBaseAllocationMode
import com.dps.setry.domain.expense.api.ExpenseBaseParticipantShare
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.participant.api.ParticipantValidationResult
import com.dps.setry.domain.participant.api.SavedParticipantName
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseCommand
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SocialResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoosePeopleSocialIntegrationTest {
    @Test
    fun `active account starts as self and friend suggestions are ordered by recent use`() = runBlocking {
        val recent = friend("recent-user", "Recently Used", "recent_user", lastUsedAt = 200)
        val other = friend("other-user", "Other Friend", "other_friend", lastUsedAt = null)
        val presenter = presenter(draft = emptyDraft(), friends = listOf(other, recent))

        val state = presenter.load()

        assertEquals(ParticipantSource.SELF, state.participants.single().source)
        assertEquals("owner-user", state.participants.single().linkedUserId)
        assertEquals(state.participants.single().id, state.payerId)
        assertEquals(listOf("Recently Used"), state.recentFriendSuggestions.map { it.name })
        assertEquals(listOf("Other Friend"), state.otherFriendSuggestions.map { it.name })
    }

    @Test
    fun `same display name remains separate with self friend and saved-name sources`() = runBlocking {
        val repository = FakeDraftRepository(emptyDraft())
        val savedNames = FakeSavedNames("Dana")
        val friend = friend("friend-user", "Dana", "dana_friend", lastUsedAt = 1)
        val presenter = presenter(repository.draft!!, listOf(friend), repository, savedNames)
        var state = presenter.load()

        state = presenter.reduce(state, ChoosePeopleUiEvent.AddFriendClick("friend-user"))
        state = presenter.reduce(state, ChoosePeopleUiEvent.AddSavedParticipantClick("Dana"))
        val result = presenter.saveDraft(state)

        assertEquals(SaveChoosePeopleResult.Saved, result)
        assertEquals(listOf("Dana", "Dana", "Dana"), repository.draft?.participants?.map { it.name })
        assertEquals(
            listOf(ParticipantSource.SELF, ParticipantSource.FRIEND, ParticipantSource.SAVED_LOCAL_NAME),
            repository.draft?.participants?.map { it.source },
        )
        assertEquals("friend-user", repository.draft?.participants?.get(1)?.linkedUserId?.value)
        assertNull(repository.draft?.participants?.get(2)?.linkedUserId)
    }

    @Test
    fun `friendship removal converts selected friend to guest without changing allocation`() = runBlocking {
        val self = Participant(
            id = ParticipantId("self-ref"),
            displayNameSnapshot = "Dana",
            creationOrder = 0,
            linkedUserId = UserId("owner-user"),
            source = ParticipantSource.SELF,
        )
        val linkedFriend = Participant(
            id = ParticipantId("friend-ref"),
            displayNameSnapshot = "Alex",
            creationOrder = 1,
            linkedUserId = UserId("friend-user"),
            source = ParticipantSource.FRIEND,
        )
        val allocation = ExpenseBaseAllocation(
            ExpenseBaseAllocationMode.Equal,
            listOf(
                ExpenseBaseParticipantShare(self.id, MoneyMinor(500)),
                ExpenseBaseParticipantShare(linkedFriend.id, MoneyMinor(500)),
            ),
        )
        val repository = FakeDraftRepository(
            emptyDraft().copy(
                participants = listOf(self, linkedFriend),
                payerId = self.id,
                baseAllocation = allocation,
            ),
        )
        val presenter = presenter(
            repository.draft!!,
            listOf(friend("friend-user", "Alex", "alex_user", lastUsedAt = 1)),
            repository,
        )
        val loaded = presenter.load()

        val reconciled = presenter.applySocialContext(
            loaded,
            ChoosePeopleSocialContext(
                ownerUserId = UserId("owner-user"),
                self = loaded.selfSuggestion,
                friends = emptyList(),
            ),
        )
        presenter.saveDraft(reconciled)

        val converted = repository.draft?.participants?.first { it.id == linkedFriend.id }
        assertEquals(ParticipantSource.REGISTERED_GUEST, converted?.source)
        assertNull(converted?.linkedUserId)
        assertEquals(linkedFriend.id, converted?.id)
        assertEquals(allocation, repository.draft?.baseAllocation)
        assertTrue("Alex" in reconciled.convertedFriendNames)
    }

    @Test
    fun `non-friend username result is added as an unlinked registered guest`() = runBlocking {
        val remote = PublicUserProfile(
            userId = UserId("registered-user"),
            username = requireNotNull(Username.parse("registered_user")),
            displayName = "Morgan",
            avatarUrl = null,
            relationshipState = RelationshipState.NONE,
        )
        val presenter = ChoosePeoplePresenter(
            draftRepository = FakeDraftRepository(emptyDraft()),
            savedParticipantRepository = FakeSavedNames(),
            validateParticipants = AlwaysValid,
            accountRepository = FakeAccountRepository(activeSession()),
            observeFriends = FakeObserveFriends(emptyList()),
            selectFriendForExpense = FakeSelectFriend,
            searchUserByUsername = object : SearchUserByUsernameUseCase {
                override suspend fun invoke(username: String) = SocialResult.Success(remote)
            },
        )
        var state = presenter.load()
        state = presenter.searchRemote(state, "registered_user")
        state = presenter.reduce(state, ChoosePeopleUiEvent.AddRegisteredGuestClick("registered-user"))

        val guest = state.participants.last()
        assertEquals(ParticipantSource.REGISTERED_GUEST, guest.source)
        assertNull(guest.linkedUserId)
        assertTrue(state.socialMessage.orEmpty().contains("cannot see this expense"))
    }

    private fun presenter(
        draft: ExpenseDraft,
        friends: List<Friend>,
        draftRepository: FakeDraftRepository = FakeDraftRepository(draft),
        savedNames: FakeSavedNames = FakeSavedNames(),
    ) = ChoosePeoplePresenter(
        draftRepository = draftRepository,
        savedParticipantRepository = savedNames,
        validateParticipants = AlwaysValid,
        accountRepository = FakeAccountRepository(activeSession()),
        observeFriends = FakeObserveFriends(friends),
        selectFriendForExpense = FakeSelectFriend,
    )

    private fun emptyDraft() = ExpenseDraft(
        id = ExpenseDraftId("draft-social"),
        receipt = Receipt(
            merchantName = "Cafe",
            currencyCode = CurrencyCode("USD"),
            items = emptyList(),
            fees = emptyList(),
            total = MoneyMinor(1_000),
        ),
        participants = emptyList(),
        payerId = ParticipantId("pending"),
        itemAssignments = emptyList(),
        feeAllocations = emptyList(),
    )

    private class FakeDraftRepository(var draft: ExpenseDraft?) : ExpenseDraftRepository {
        override suspend fun getDraft(): ExpenseDraft? = draft
        override suspend fun saveDraft(draft: ExpenseDraft) { this.draft = draft }
        override suspend fun clearDraft() { draft = null }
    }

    private class FakeSavedNames(vararg values: String) : SavedParticipantRepository {
        private val values = values.toMutableList()
        override suspend fun getSavedParticipantNames() = values.map(::SavedParticipantName)
        override suspend fun addSavedParticipantName(name: SavedParticipantName) {
            if (values.none { it.equals(name.value, true) }) values += name.value
        }
        override suspend fun deleteSavedParticipantName(name: SavedParticipantName) {
            values.removeAll { it.equals(name.value, true) }
        }
    }

    private class FakeAccountRepository(private val session: AccountSessionState) : AccountRepository {
        override fun observeSession(): Flow<AccountSessionState> = flowOf(session)
        override suspend fun resolve(forceRefresh: Boolean) = session
        override suspend fun activate(command: ActivateAccountCommand) = session
        override suspend fun requestDeletion() = session
        override suspend fun cancelDeletion() = session
        override suspend fun lock() = Unit
    }

    private class FakeObserveFriends(private val friends: List<Friend>) : ObserveFriendsUseCase {
        override fun invoke(ownerUserId: UserId): Flow<List<Friend>> = flowOf(friends)
    }

    private object FakeSelectFriend : SelectFriendForExpenseUseCase {
        override fun invoke(command: SelectFriendForExpenseCommand) = Participant(
            id = command.participantId,
            displayNameSnapshot = command.friend.profile.displayName,
            creationOrder = command.creationOrder,
            linkedUserId = command.friend.profile.userId,
            source = ParticipantSource.FRIEND,
        )
    }

    private object AlwaysValid : ValidateParticipantsUseCase {
        override fun validate(participants: List<Participant>, payerId: ParticipantId) =
            ParticipantValidationResult.Valid
    }
}

private fun friend(
    userId: String,
    displayName: String,
    username: String,
    lastUsedAt: Long?,
) = Friend(
    profile = PublicUserProfile(
        userId = UserId(userId),
        username = requireNotNull(Username.parse(username)),
        displayName = displayName,
        avatarUrl = null,
        relationshipState = RelationshipState.FRIEND,
    ),
    friendshipCreatedAtEpochMillis = 1,
    lastUsedAtEpochMillis = lastUsedAt,
)

private fun activeSession(): AccountSessionState = AccountSessionState.Ready(
    account = Account(
        id = AccountId("owner-user"),
        state = AccountState.Active,
        profile = Profile(
            ownerAccountId = AccountId("owner-user"),
            username = requireNotNull(Username.parse("owner_user")),
            displayName = "Dana",
            version = ProfileVersion(1),
            avatar = ProfileAvatar(AvatarState.None, false, 0),
            updatedAt = "2026-08-02T00:00:00Z",
        ),
    ),
)
