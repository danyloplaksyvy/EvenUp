package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expense.api.ExpenseSaveResult
import com.dps.setry.data.expense.api.ExpenseSaveTarget
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.sharing.api.SavedShareLink
import com.dps.setry.domain.expense.api.CalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.expense.api.ExpenseId
import com.dps.setry.domain.expense.api.ExpenseBaseAllocation
import com.dps.setry.domain.expense.api.ExpenseBaseAllocationMode
import com.dps.setry.domain.expense.api.ExpenseBaseParticipantShare
import com.dps.setry.domain.expense.api.ExpenseSummary
import com.dps.setry.domain.expense.api.FinalExpenseValidationError
import com.dps.setry.domain.expense.api.FinalExpenseValidationResult
import com.dps.setry.domain.expense.api.FinalizedExpensePayload
import com.dps.setry.domain.expense.api.ParticipantExpenseSummary
import com.dps.setry.domain.expense.api.SettlementRow
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.expenseinput.api.AiExpenseSession
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileAvatar
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.AvatarState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.sharing.api.ShareLink
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupNameError
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.group.api.MemberBalance
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupSelection
import com.dps.setry.feature.expenseflow.impl.group.FakeGroupRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseSaverTest {
    @Test
    fun `save generates guest passcode and returns it with share link`() = runBlocking {
        val expenseRepository = FakeExpenseRepository()
        val draftRepository = FakeExpenseDraftRepository(reviewExpenseDraft(currencyCode = "USD"))
        val sessionRepository = FakeAiExpenseSessionRepository(AiExpenseSession("session-1", description = "Dinner"))
        val presenter = presenter(
            draftRepository = draftRepository,
            expenseRepository = expenseRepository,
            generateGuestPasscode = FakeGenerateGuestPasscodeUseCase("KTRQ"),
            aiSessionRepository = sessionRepository,
        )

        val result = presenter.saveDraft()

        assertEquals(SaveExpenseResult.Saved("https://example.test/e/share-1", "KTRQ"), result)
        assertEquals("KTRQ", expenseRepository.savedPayload?.guestPasscode)
        assertNull(draftRepository.draft)
        assertNull(sessionRepository.current.value)
    }

    @Test
    fun `invalid save preserves draft and AI session`() = runBlocking {
        val draftRepository = FakeExpenseDraftRepository(reviewExpenseDraft(currencyCode = "USD"))
        val sessionRepository = FakeAiExpenseSessionRepository(AiExpenseSession("session-1", description = "Dinner"))
        val presenter = presenter(
            draftRepository = draftRepository,
            aiSessionRepository = sessionRepository,
            validationErrors = setOf(FinalExpenseValidationError.InvalidReceipt),
        )

        val result = presenter.saveDraft()

        assertTrue(result is SaveExpenseResult.Invalid)
        assertTrue(draftRepository.draft != null)
        assertTrue(sessionRepository.current.value != null)
    }

    @Test
    fun `worker save failure preserves draft and AI session`() = runBlocking {
        val draftRepository = FakeExpenseDraftRepository(reviewExpenseDraft(currencyCode = "USD"))
        val sessionRepository = FakeAiExpenseSessionRepository(AiExpenseSession("session-1", description = "Dinner"))
        val presenter = presenter(
            draftRepository = draftRepository,
            aiSessionRepository = sessionRepository,
            expenseRepository = FakeExpenseRepository(shouldFail = true),
        )

        val result = runCatching { presenter.saveDraft() }

        assertTrue(result.isFailure)
        assertTrue(draftRepository.draft != null)
        assertTrue(sessionRepository.current.value != null)
    }

    @Test
    fun `active Setry account selects authenticated v2 while signed out selects anonymous v1`() = runBlocking {
        val activeExpenseRepository = FakeExpenseRepository()
        presenter(
            expenseRepository = activeExpenseRepository,
            accountRepository = FakeAccountRepository(activeAccountSession()),
            observeFriends = FakeObserveFriends(emptyList()),
        ).saveDraft()
        val anonymousExpenseRepository = FakeExpenseRepository()
        presenter(
            expenseRepository = anonymousExpenseRepository,
            accountRepository = FakeAccountRepository(AccountSessionState.SignedOut),
        ).saveDraft()

        assertEquals(ExpenseSaveTarget.AuthenticatedV2, activeExpenseRepository.savedTarget)
        assertEquals(ExpenseSaveTarget.AnonymousV1, anonymousExpenseRepository.savedTarget)
    }

    @Test
    fun `ineligible linked friend requires confirmation then converts without changing allocations`() = runBlocking {
        val friendId = ParticipantId("storak")
        val friendUserId = UserId("friend-account")
        val allocation = ExpenseBaseAllocation(
            mode = ExpenseBaseAllocationMode.Equal,
            shares = listOf(
                ExpenseBaseParticipantShare(ParticipantId("payer"), MoneyMinor(5_000)),
                ExpenseBaseParticipantShare(friendId, MoneyMinor(5_000)),
            ),
        )
        val draft = reviewExpenseDraft("USD").copy(
            participants = reviewExpenseParticipants().map { participant ->
                if (participant.id == friendId) {
                    participant.copy(
                        linkedUserId = friendUserId,
                        source = ParticipantSource.FRIEND,
                    )
                } else participant
            },
            baseAllocation = allocation,
        )
        val draftRepository = FakeExpenseDraftRepository(draft)
        val expenseRepository = FakeExpenseRepository()
        val presenter = presenter(
            draft = draft,
            draftRepository = draftRepository,
            expenseRepository = expenseRepository,
            accountRepository = FakeAccountRepository(activeAccountSession()),
            observeFriends = FakeObserveFriends(emptyList()),
            convertLinkedParticipantsToGuests = FakeConvertLinkedParticipantsToGuests,
        )

        val first = presenter.saveDraft()
        assertTrue(first is SaveExpenseResult.LinkedParticipantsRequireGuestConversion)
        assertNull(expenseRepository.savedTarget)

        val saved = presenter.convertLinkedParticipantsToGuestsAndSave(setOf(friendId))

        assertTrue(saved is SaveExpenseResult.Saved)
        assertEquals(ExpenseSaveTarget.AuthenticatedV2, expenseRepository.savedTarget)
        val converted = expenseRepository.savedPayload?.participants?.first { it.id == friendId }
        assertEquals(ParticipantSource.REGISTERED_GUEST, converted?.source)
        assertNull(converted?.linkedUserId)
        assertEquals(allocation, expenseRepository.savedPayload?.baseAllocation)
    }

    @Test
    fun `server eligibility race returns conversion prompt and confirmed retry succeeds`() = runBlocking {
        val participantId = ParticipantId("storak")
        val friendUserId = UserId("friend-account")
        val linkedDraft = reviewExpenseDraft("USD").copy(
            participants = reviewExpenseParticipants().map { participant ->
                if (participant.id == participantId) {
                    participant.copy(linkedUserId = friendUserId, source = ParticipantSource.FRIEND)
                } else participant
            },
        )
        val repository = FakeExpenseRepository(rejectLinkedParticipantIds = setOf(participantId))
        val presenter = presenter(
            draft = linkedDraft,
            draftRepository = FakeExpenseDraftRepository(linkedDraft),
            expenseRepository = repository,
            accountRepository = FakeAccountRepository(activeAccountSession()),
            observeFriends = FakeObserveFriends(
                listOf(
                    Friend(
                        profile = PublicUserProfile(
                            userId = friendUserId,
                            username = requireNotNull(Username.parse("friend_user")),
                            displayName = "Storak",
                            avatarUrl = null,
                            relationshipState = RelationshipState.FRIEND,
                        ),
                        friendshipCreatedAtEpochMillis = 1,
                        lastUsedAtEpochMillis = null,
                    ),
                ),
            ),
            convertLinkedParticipantsToGuests = FakeConvertLinkedParticipantsToGuests,
        )

        val rejected = presenter.saveDraft()
        val saved = presenter.convertLinkedParticipantsToGuestsAndSave(setOf(participantId))

        assertTrue(rejected is SaveExpenseResult.LinkedParticipantsRequireGuestConversion)
        assertTrue(saved is SaveExpenseResult.Saved)
        assertEquals(ParticipantSource.REGISTERED_GUEST, repository.savedPayload?.participants?.first { it.id == participantId }?.source)
    }

    @Test
    fun `a signed-in save sends the chosen group and remembers it for next time`() = runBlocking {
        val groups = FakeGroupRepository()
        val accounts = FakeAccountRepository(activeAccountSession())
        val selection = ExpenseGroupSelection(accounts, groups, PreselectLastUsed) { "USD" }
        selection.start("flow-1", explicitGroupId = "g-1", forFriend = false)
        val repository = FakeExpenseRepository()

        val result = presenter(expenseRepository = repository, accountRepository = accounts, groupSelection = selection).saveDraft()

        assertEquals("g-1", repository.savedPayload?.groupId)
        assertEquals("g-1", (result as SaveExpenseResult.Saved).groupId)
        assertEquals(GroupId("g-1"), groups.lastUsed)
    }

    @Test
    fun `an anonymous save never carries a group`() = runBlocking {
        val groups = FakeGroupRepository()
        val selection = ExpenseGroupSelection(FakeAccountRepository(activeAccountSession()), groups, PreselectLastUsed) { "USD" }
        selection.start("flow-1", explicitGroupId = "g-1", forFriend = false)
        val repository = FakeExpenseRepository()

        presenter(
            expenseRepository = repository,
            accountRepository = FakeAccountRepository(AccountSessionState.SignedOut),
            groupSelection = selection,
        ).saveDraft()

        assertNull(repository.savedPayload?.groupId)
        assertNull(groups.lastUsed)
    }

    private fun presenter(
        currencyCode: String = "USD",
        draft: ExpenseDraft = reviewExpenseDraft(currencyCode = currencyCode),
        summary: ExpenseSummary = reviewExpenseSummary(),
        validationErrors: Set<FinalExpenseValidationError> = emptySet(),
        draftRepository: FakeExpenseDraftRepository = FakeExpenseDraftRepository(draft),
        expenseRepository: FakeExpenseRepository = FakeExpenseRepository(),
        generateGuestPasscode: GenerateGuestPasscodeUseCase = FakeGenerateGuestPasscodeUseCase("KTRQ"),
        aiSessionRepository: AiExpenseSessionRepository? = null,
        accountRepository: AccountRepository? = null,
        observeFriends: ObserveFriendsUseCase? = null,
        convertLinkedParticipantsToGuests: ConvertLinkedParticipantsToGuestsUseCase? = null,
        groupSelection: ExpenseGroupSelection? = null,
    ): ExpenseSaver {
        return ExpenseSaver(
            draftRepository = draftRepository,
            expenseRepository = expenseRepository,
            validateExpenseBeforeSave = FakeValidateExpenseBeforeSaveUseCase(summary, validationErrors),
            generateGuestPasscode = generateGuestPasscode,
            aiSessionRepository = aiSessionRepository,
            accountRepository = accountRepository,
            observeFriends = observeFriends,
            convertLinkedParticipantsToGuests = convertLinkedParticipantsToGuests,
            groupSelection = groupSelection,
        )
    }

    private class FakeAiExpenseSessionRepository(initial: AiExpenseSession?) : AiExpenseSessionRepository {
        val current = MutableStateFlow(initial)
        override val session: Flow<AiExpenseSession?> = current

        override suspend fun getSession(): AiExpenseSession? = current.value

        override suspend fun saveSession(session: AiExpenseSession) {
            current.value = session
        }

        override suspend fun clearSession() {
            current.value = null
        }
    }

    private class FakeExpenseDraftRepository(
        var draft: ExpenseDraft?,
    ) : ExpenseDraftRepository {
        override suspend fun getDraft(): ExpenseDraft? = draft

        override suspend fun saveDraft(draft: ExpenseDraft) {
            this.draft = draft
        }

        override suspend fun clearDraft() {
            draft = null
        }
    }

    private class FakeExpenseRepository(
        private val shouldFail: Boolean = false,
        private val rejectLinkedParticipantIds: Set<ParticipantId> = emptySet(),
    ) : ExpenseRepository {
        var savedPayload: FinalizedExpensePayload? = null
        var savedTarget: ExpenseSaveTarget? = null

        override suspend fun getExpense(
            expenseId: String,
        ): com.dps.setry.domain.expense.api.SavedExpense = error("Not used by save-flow tests")

        override suspend fun saveFinalizedExpense(payload: FinalizedExpensePayload): SavedShareLink {
            if (shouldFail) error("Worker unavailable")
            savedPayload = payload
            return SavedShareLink(
                expenseId = ExpenseId("expense-1"),
                shareLink = ShareLink(shareId = "share-1", publicUrl = "https://example.test/e/share-1"),
            )
        }

        override suspend fun saveFinalizedExpense(
            payload: FinalizedExpensePayload,
            target: ExpenseSaveTarget,
        ): ExpenseSaveResult {
            savedTarget = target
            val rejected = payload.participants
                .filter { it.id in rejectLinkedParticipantIds && it.linkedUserId != null }
                .mapTo(mutableSetOf()) { it.id }
            if (rejected.isNotEmpty()) return ExpenseSaveResult.InvalidLinkedParticipants(rejected)
            return ExpenseSaveResult.Saved(saveFinalizedExpense(payload))
        }
    }

    private class FakeAccountRepository(
        private val state: AccountSessionState,
    ) : AccountRepository {
        override fun observeSession(): Flow<AccountSessionState> = flowOf(state)
        override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = state
        override suspend fun activate(command: ActivateAccountCommand): AccountSessionState = state
        override suspend fun requestDeletion(): AccountSessionState = state
        override suspend fun cancelDeletion(): AccountSessionState = state
        override suspend fun lock() = Unit
    }

    private class FakeObserveFriends(private val friends: List<Friend>) : ObserveFriendsUseCase {
        override fun invoke(ownerUserId: UserId): Flow<List<Friend>> = flowOf(friends)
    }

    private object FakeConvertLinkedParticipantsToGuests : ConvertLinkedParticipantsToGuestsUseCase {
        override fun invoke(
            participants: List<Participant>,
            participantIds: Set<ParticipantId>,
        ): List<Participant> = participants.map { participant ->
            if (participant.id in participantIds && participant.source == ParticipantSource.FRIEND) {
                participant.copy(linkedUserId = null, source = ParticipantSource.REGISTERED_GUEST)
            } else participant
        }
    }

    private class FakeGenerateGuestPasscodeUseCase(
        private val passcode: String,
    ) : GenerateGuestPasscodeUseCase {
        override fun generate(): String = passcode
    }

    private class FakeCalculateExpenseSummaryUseCase(
        private val summary: ExpenseSummary,
    ) : CalculateExpenseSummaryUseCase {
        override fun calculate(
            receipt: Receipt,
            participants: List<Participant>,
            payerId: ParticipantId,
            itemAssignments: List<com.dps.setry.domain.expense.api.ItemAssignment>,
            feeAllocations: List<com.dps.setry.domain.expense.api.FeeAllocation>,
        ): ExpenseSummary = summary
    }

    private class FakeValidateExpenseBeforeSaveUseCase(
        private val summary: ExpenseSummary,
        private val validationErrors: Set<FinalExpenseValidationError>,
    ) : ValidateExpenseBeforeSaveUseCase {
        override fun validateAndBuildPayload(draft: ExpenseDraft): FinalExpenseValidationResult {
            if (validationErrors.isNotEmpty()) {
                return FinalExpenseValidationResult.Invalid(validationErrors)
            }
            return FinalExpenseValidationResult.Valid(
                FinalizedExpensePayload(
                    draftId = draft.id,
                    receipt = draft.receipt,
                    participants = draft.participants,
                    payerId = draft.payerId,
                    itemAssignments = draft.itemAssignments,
                    feeAllocations = draft.feeAllocations,
                    summary = summary,
                    baseAllocation = draft.baseAllocation,
                ),
            )
        }
    }
}

private fun activeAccountSession(): AccountSessionState = AccountSessionState.Ready(
    account = Account(
        id = AccountId("active-account"),
        state = AccountState.Active,
        profile = Profile(
            ownerAccountId = AccountId("active-account"),
            username = requireNotNull(Username.parse("active_user")),
            displayName = "Active User",
            version = ProfileVersion(1),
            avatar = ProfileAvatar(AvatarState.None, available = false, revision = 0),
            updatedAt = "2026-08-02T00:00:00Z",
        ),
    ),
)

private fun reviewExpenseDraft(currencyCode: String): ExpenseDraft {
    return ExpenseDraft(
        id = ExpenseDraftId("draft-1"),
        receipt = Receipt(
            merchantName = "Taberna",
            currencyCode = CurrencyCode(currencyCode),
            items = emptyList(),
            fees = emptyList(),
            total = MoneyMinor(10_000),
        ),
        participants = reviewExpenseParticipants(),
        payerId = ParticipantId("payer"),
        itemAssignments = emptyList(),
        feeAllocations = emptyList(),
    )
}

private fun reviewExpenseParticipants(): List<Participant> {
    return listOf(
        Participant(id = ParticipantId("payer"), displayNameSnapshot = "Kehn", creationOrder = 0),
        Participant(id = ParticipantId("storak"), displayNameSnapshot = "Storak", creationOrder = 1),
        Participant(id = ParticipantId("billy"), displayNameSnapshot = "Billy", creationOrder = 2),
        Participant(id = ParticipantId("danya"), displayNameSnapshot = "Danya", creationOrder = 3),
    )
}

private fun reviewExpenseSummary(
    payerShare: MoneyMinor = MoneyMinor(1_500),
    payerNetBalance: MoneyMinor = MoneyMinor(8_500),
): ExpenseSummary {
    return ExpenseSummary(
        receiptTotal = MoneyMinor(10_000),
        participantSummaries = listOf(
            ParticipantExpenseSummary(
                participantId = ParticipantId("payer"),
                assignedItemTotal = MoneyMinor(1_200),
                allocatedFeeTotal = MoneyMinor(300),
                personShare = payerShare,
                amountPaid = MoneyMinor(10_000),
                netBalance = payerNetBalance,
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("storak"),
                assignedItemTotal = MoneyMinor(3_500),
                allocatedFeeTotal = MoneyMinor(500),
                personShare = MoneyMinor(4_000),
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor(-4_000),
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("billy"),
                assignedItemTotal = MoneyMinor(4_000),
                allocatedFeeTotal = MoneyMinor(500),
                personShare = MoneyMinor(4_500),
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor(-4_500),
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("danya"),
                assignedItemTotal = MoneyMinor.Zero,
                allocatedFeeTotal = MoneyMinor.Zero,
                personShare = MoneyMinor.Zero,
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor.Zero,
            ),
        ),
        settlementRows = listOf(
            SettlementRow(
                fromParticipantId = ParticipantId("storak"),
                toParticipantId = ParticipantId("payer"),
                amount = MoneyMinor(4_000),
            ),
            SettlementRow(
                fromParticipantId = ParticipantId("billy"),
                toParticipantId = ParticipantId("payer"),
                amount = MoneyMinor(4_500),
            ),
        ),
    )
}

private fun reviewSettledExpenseSummary(): ExpenseSummary {
    return ExpenseSummary(
        receiptTotal = MoneyMinor(10_000),
        participantSummaries = listOf(
            ParticipantExpenseSummary(
                participantId = ParticipantId("payer"),
                assignedItemTotal = MoneyMinor(10_000),
                allocatedFeeTotal = MoneyMinor.Zero,
                personShare = MoneyMinor(10_000),
                amountPaid = MoneyMinor(10_000),
                netBalance = MoneyMinor.Zero,
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("storak"),
                assignedItemTotal = MoneyMinor.Zero,
                allocatedFeeTotal = MoneyMinor.Zero,
                personShare = MoneyMinor.Zero,
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor.Zero,
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("billy"),
                assignedItemTotal = MoneyMinor.Zero,
                allocatedFeeTotal = MoneyMinor.Zero,
                personShare = MoneyMinor.Zero,
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor.Zero,
            ),
            ParticipantExpenseSummary(
                participantId = ParticipantId("danya"),
                assignedItemTotal = MoneyMinor.Zero,
                allocatedFeeTotal = MoneyMinor.Zero,
                personShare = MoneyMinor.Zero,
                amountPaid = MoneyMinor.Zero,
                netBalance = MoneyMinor.Zero,
            ),
        ),
        settlementRows = emptyList(),
    )
}

private object PreselectLastUsed : GroupRules {
    override fun validateName(name: String): Pair<String?, GroupNameError?> = name to null
    override fun standing(balances: List<CurrencyAmount>, total: ConvertedTotal?): GroupStanding = GroupStanding.AllSquare
    override fun overallStanding(overview: GroupsOverview): GroupStanding = GroupStanding.AllSquare
    override fun orderMemberBalances(balances: List<MemberBalance>): List<MemberBalance> = balances
    override fun canLeave(detail: GroupDetail): Boolean = true
    override fun preselectGroup(lastUsed: GroupId?, groups: List<GroupSummary>): GroupSummary? =
        groups.firstOrNull { it.id == lastUsed }
}
