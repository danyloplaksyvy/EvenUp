package com.dps.setry.feature.expenseflow.impl.choosepeople

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.participant.api.ParticipantValidationError
import com.dps.setry.domain.participant.api.SavedParticipantName
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseCommand
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.SocialAnalyticsEvent
import com.dps.setry.domain.social.api.SocialAnalyticsEventName
import com.dps.setry.domain.social.api.SocialAnalyticsOutcome
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupPerson
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChoosePeoplePresenter(
    private val draftRepository: ExpenseDraftRepository,
    private val savedParticipantRepository: SavedParticipantRepository,
    private val validateParticipants: ValidateParticipantsUseCase,
    private val accountRepository: AccountRepository? = null,
    private val observeFriends: ObserveFriendsUseCase? = null,
    private val refreshFriends: RefreshFriendsUseCase? = null,
    private val searchUserByUsername: SearchUserByUsernameUseCase? = null,
    private val selectFriendForExpense: SelectFriendForExpenseUseCase? = null,
    private val sendFriendRequest: SendFriendRequestUseCase? = null,
    private val analytics: SocialAnalytics? = null,
    private val pendingExpenseFriend: PendingExpenseFriendSelection? = null,
    /** The chosen group's members, when the expense goes into a group. */
    private val groupMembers: (suspend () -> List<ExpenseGroupPerson>?)? = null,
) {
    suspend fun load(): ChoosePeopleUiState {
        val draft = draftRepository.getDraft() ?: return ChoosePeopleUiState(
            isLoading = false,
            missingDraft = true,
            submitError = "No receipt draft was found.",
        )
        val savedNames = savedNames()
        val baseContext = accountRepository?.resolve(false)?.toSocialContext(emptyList())
        val context = baseContext?.ownerUserId?.let { owner ->
            observeFriends?.invoke(owner)?.first()?.let { friends -> baseContext.copy(friends = friends) }
        } ?: baseContext

        var participants = draft.participants.mapIndexed { index, participant -> participant.toUi(index) }
        var payerId = draft.payerId.value.takeIf { id -> participants.any { participant -> participant.id == id } }
            ?: participants.firstOrNull()?.id
        if (participants.isEmpty() && context?.self != null) {
            val self = context.self.toSelfParticipant(colorIndex = 0)
            // In a group everyone in it starts on the expense; people are left out on Split.
            val others = groupMembers?.invoke().orEmpty().filterNot { it.isYou || it.userId == self.linkedUserId }
            participants = listOf(self) + others.mapIndexed { index, member -> member.toParticipant(colorIndex = index + 1) }
            payerId = self.id
        }

        var state = applySocialContext(
            state = ChoosePeopleUiState(
                isLoading = false,
                participants = participants,
                payerId = payerId,
                savedSuggestions = savedNames.toSuggestions(participants, query = ""),
            ),
            context = context ?: ChoosePeopleSocialContext(),
        )
        pendingExpenseFriend?.consume()?.let { selected ->
            state = addFriend(state, selected.value)
        }
        return state
    }

    fun observeSocialContext(): Flow<ChoosePeopleSocialContext> {
        val accounts = accountRepository ?: return flowOf(ChoosePeopleSocialContext())
        val friends = observeFriends
        return accounts.observeSession().flatMapLatest { session ->
            val base = session.toSocialContext(emptyList())
            val owner = base.ownerUserId
            if (owner == null || friends == null) {
                flowOf(base)
            } else {
                channelFlow {
                    // The saved list may predate a request accepted on another phone: refresh it
                    // in the background; the observed list updates when the refresh lands.
                    if (session is AccountSessionState.Ready) launch { refreshFriends?.invoke(owner) }
                    friends(owner).collect { send(base.copy(friends = it)) }
                }
            }
        }
    }

    fun applySocialContext(
        state: ChoosePeopleUiState,
        context: ChoosePeopleSocialContext,
    ): ChoosePeopleUiState {
        val activeFriendIds = context.friends.mapTo(mutableSetOf()) { it.profile.userId.value }
        val convertedNames = mutableListOf<String>()
        val reconciled = state.participants.map { participant ->
            if (
                participant.source == ParticipantSource.FRIEND &&
                participant.linkedUserId !in activeFriendIds
            ) {
                convertedNames += participant.name
                participant.copy(linkedUserId = null, source = ParticipantSource.REGISTERED_GUEST)
            } else {
                participant
            }
        }
        val allFriends = context.friends
            .sortedWith(
                compareByDescending<Friend> { it.lastUsedAtEpochMillis != null }
                    .thenByDescending { it.lastUsedAtEpochMillis ?: Long.MIN_VALUE }
                    .thenBy { it.profile.displayName.lowercase() },
            )
            .map { it.toSuggestion() }
        return state.copy(
            participants = reconciled,
            selfSuggestion = context.self?.takeUnless { self ->
                reconciled.any { it.linkedUserId == self.userId }
            },
            allFriendSuggestions = allFriends,
            socialOffline = context.offline,
            convertedFriendNames = (state.convertedFriendNames + convertedNames).distinct(),
        ).filterSocialSuggestions(state.participantNameInput)
    }

    suspend fun reduce(
        state: ChoosePeopleUiState,
        event: ChoosePeopleUiEvent,
    ): ChoosePeopleUiState {
        val clearedState = state.copy(fieldErrors = emptyMap(), submitError = null)
        return when (event) {
            is ChoosePeopleUiEvent.ParticipantNameInputChanged -> {
                val value = event.value
                clearedState.copy(
                    participantNameInput = value,
                    remoteSuggestion = null,
                    isRemoteSearching = false,
                    socialMessage = null,
                    savedSuggestions = savedNames().toSuggestions(clearedState.participants, value),
                ).filterSocialSuggestions(value)
            }
            ChoosePeopleUiEvent.AddParticipantClick -> addUnlinkedParticipant(
                clearedState,
                clearedState.participantNameInput,
                ParticipantSource.MANUAL_GUEST,
            )
            is ChoosePeopleUiEvent.AddSavedParticipantClick -> addUnlinkedParticipant(
                clearedState,
                event.name,
                ParticipantSource.SAVED_LOCAL_NAME,
            )
            is ChoosePeopleUiEvent.DeleteSavedParticipantClick -> deleteSavedParticipant(clearedState, event.name)
            is ChoosePeopleUiEvent.AddSelfClick -> addSelf(clearedState, event.userId)
            is ChoosePeopleUiEvent.AddFriendClick -> addFriend(clearedState, event.userId)
            is ChoosePeopleUiEvent.AddRegisteredGuestClick -> addRegisteredGuest(clearedState, event.userId)
            is ChoosePeopleUiEvent.SendGuestFriendRequestClick -> sendGuestRequest(clearedState, event.userId)
            is ChoosePeopleUiEvent.RemoveParticipantClick -> removeParticipant(clearedState, event.participantId)
            is ChoosePeopleUiEvent.PayerSelected -> clearedState.copy(payerId = event.participantId)
            ChoosePeopleUiEvent.ClearSocialMessage -> clearedState.copy(
                socialMessage = null,
                convertedFriendNames = emptyList(),
            )
            ChoosePeopleUiEvent.BackClick,
            ChoosePeopleUiEvent.ContinueClick,
            -> state
        }
    }

    suspend fun searchRemote(state: ChoosePeopleUiState, query: String): ChoosePeopleUiState {
        val search = searchUserByUsername ?: return state.copy(isRemoteSearching = false)
        val normalized = Username.parse(query)?.value
            ?: return state.copy(isRemoteSearching = false, remoteSuggestion = null)
        val searching = state.copy(isRemoteSearching = true, remoteSuggestion = null, socialMessage = null)
        analytics?.record(SocialAnalyticsEvent(SocialAnalyticsEventName.FRIEND_SEARCH_STARTED))
        return when (val result = search(normalized)) {
            is SocialResult.Success -> {
                val suggestion = result.value
                    ?.takeUnless { profile -> profile.relationshipState == RelationshipState.SELF }
                    ?.takeUnless { profile -> state.participants.any { it.linkedUserId == profile.userId.value } }
                    ?.let { profile ->
                        SocialPersonSuggestionUiState(
                            userId = profile.userId.value,
                            name = profile.displayName,
                            username = profile.username.value,
                            avatarUrl = profile.avatarUrl,
                            relationshipState = profile.relationshipState,
                        )
                    }
                analytics?.record(
                    SocialAnalyticsEvent(
                        if (suggestion == null) SocialAnalyticsEventName.FRIEND_SEARCH_NO_RESULT
                        else SocialAnalyticsEventName.FRIEND_SEARCH_RESULT,
                        SocialAnalyticsOutcome.SUCCESS,
                    ),
                )
                searching.copy(isRemoteSearching = false, remoteSuggestion = suggestion)
            }
            is SocialResult.Failure -> searching.copy(
                isRemoteSearching = false,
                socialMessage = result.reason.toSearchMessage(),
            )
        }
    }

    suspend fun saveDraft(state: ChoosePeopleUiState): SaveChoosePeopleResult {
        val draft = draftRepository.getDraft() ?: return SaveChoosePeopleResult.MissingDraft
        val participants = state.participants.mapIndexed { index, participant ->
            Participant(
                id = ParticipantId(participant.id),
                displayNameSnapshot = participant.name.trim(),
                creationOrder = index,
                linkedUserId = participant.linkedUserId?.let(::UserId),
                source = participant.source,
            )
        }
        val payerId = state.payerId?.let(::ParticipantId) ?: ParticipantId(MISSING_PAYER_ID)
        val validation = validateParticipants.validate(participants = participants, payerId = payerId)
        if (!validation.isValid) {
            return SaveChoosePeopleResult.Invalid(validation.errors.toFieldErrors())
        }

        val membershipChanged = draft.participants.map { it.id } != participants.map { it.id }
        draftRepository.saveDraft(
            draft.copy(
                participants = participants,
                payerId = payerId,
                itemAssignments = if (membershipChanged) emptyList() else draft.itemAssignments,
                feeAllocations = if (membershipChanged) emptyList() else draft.feeAllocations,
                baseAllocation = if (membershipChanged) null else draft.baseAllocation,
            ),
        )
        participants
            .filter { it.source in setOf(ParticipantSource.MANUAL_GUEST, ParticipantSource.SAVED_LOCAL_NAME) }
            .forEach { savedParticipantRepository.addSavedParticipantName(SavedParticipantName(it.name)) }
        return SaveChoosePeopleResult.Saved
    }

    private suspend fun addUnlinkedParticipant(
        state: ChoosePeopleUiState,
        rawName: String,
        source: ParticipantSource,
    ): ChoosePeopleUiState {
        val name = rawName.trim()
        if (name.isBlank()) return state.copy(fieldErrors = mapOf("participantName" to "Enter a name."))
        if (name.length > MAX_PARTICIPANT_NAME_LENGTH) {
            return state.copy(fieldErrors = mapOf("participantName" to "Use $MAX_PARTICIPANT_NAME_LENGTH characters or fewer."))
        }
        if (state.participants.any { it.source == source && it.name.equals(name, ignoreCase = true) }) {
            return state.copy(fieldErrors = mapOf("participantName" to "$name is already selected as ${source.label.lowercase()}."))
        }
        return addParticipant(
            state = state,
            participant = ChoosePeopleParticipantUiState(
                id = newParticipantId(),
                name = name,
                colorIndex = state.participants.size,
                source = source,
            ),
        )
    }

    private suspend fun addSelf(state: ChoosePeopleUiState, userId: String): ChoosePeopleUiState {
        val self = state.selfSuggestion?.takeIf { it.userId == userId } ?: return state
        return addParticipant(state, self.toSelfParticipant(state.participants.size))
    }

    private suspend fun addFriend(state: ChoosePeopleUiState, userId: String): ChoosePeopleUiState {
        if (state.participants.any { it.linkedUserId == userId }) return state
        val friend = state.allFriendSuggestions.firstOrNull { it.userId == userId }
            ?: state.remoteSuggestion?.takeIf { it.userId == userId && it.isFriend }
            ?: return state
        val participant = selectFriendForExpense?.invoke(
            SelectFriendForExpenseCommand(
                participantId = ParticipantId(newParticipantId()),
                friend = friend.toFriend(),
                creationOrder = state.participants.size,
            ),
        ) ?: Participant(
            id = ParticipantId(newParticipantId()),
            displayNameSnapshot = friend.name,
            creationOrder = state.participants.size,
            linkedUserId = UserId(friend.userId),
            source = ParticipantSource.FRIEND,
        )
        analytics?.record(
            SocialAnalyticsEvent(SocialAnalyticsEventName.FRIEND_SELECTED_FOR_EXPENSE, SocialAnalyticsOutcome.SUCCESS),
        )
        return addParticipant(state, participant.toUi(state.participants.size))
    }

    private suspend fun addRegisteredGuest(state: ChoosePeopleUiState, userId: String): ChoosePeopleUiState {
        val profile = state.remoteSuggestion?.takeIf { it.userId == userId && !it.isFriend } ?: return state
        analytics?.record(
            SocialAnalyticsEvent(SocialAnalyticsEventName.GUEST_SELECTED_FOR_EXPENSE, SocialAnalyticsOutcome.SUCCESS),
        )
        return addParticipant(
            state,
            ChoosePeopleParticipantUiState(
                id = newParticipantId(),
                name = profile.name,
                colorIndex = state.participants.size,
                source = ParticipantSource.REGISTERED_GUEST,
            ),
        ).copy(
            socialMessage = "${profile.name} was added as a guest and cannot see this expense.",
        )
    }

    private suspend fun sendGuestRequest(state: ChoosePeopleUiState, userId: String): ChoosePeopleUiState {
        val send = sendFriendRequest ?: return state
        return when (val result = send(UserId(userId))) {
            is SocialResult.Success -> {
                analytics?.record(
                    SocialAnalyticsEvent(SocialAnalyticsEventName.FRIEND_REQUEST_SENT, SocialAnalyticsOutcome.SUCCESS),
                )
                state.copy(
                    remoteSuggestion = state.remoteSuggestion?.copy(
                        relationshipState = RelationshipState.OUTGOING_PENDING,
                    ),
                    socialMessage = "Friend request sent.",
                )
            }
            is SocialResult.Failure -> state.copy(socialMessage = result.reason.toMutationMessage())
        }
    }

    private suspend fun addParticipant(
        state: ChoosePeopleUiState,
        participant: ChoosePeopleParticipantUiState,
    ): ChoosePeopleUiState {
        val participants = state.participants + participant
        return state.copy(
            participantNameInput = "",
            participants = participants,
            payerId = state.payerId ?: participant.id,
            selfSuggestion = state.selfSuggestion?.takeUnless { it.userId == participant.linkedUserId },
            remoteSuggestion = null,
            savedSuggestions = savedNames().toSuggestions(participants, query = ""),
        ).filterSocialSuggestions("")
    }

    private suspend fun deleteSavedParticipant(state: ChoosePeopleUiState, rawName: String): ChoosePeopleUiState {
        val name = rawName.trim()
        if (name.isNotBlank()) savedParticipantRepository.deleteSavedParticipantName(SavedParticipantName(name))
        return state.copy(savedSuggestions = savedNames().toSuggestions(state.participants, state.participantNameInput))
    }

    private suspend fun removeParticipant(state: ChoosePeopleUiState, participantId: String): ChoosePeopleUiState {
        val removed = state.participants.firstOrNull { it.id == participantId }
        val participants = state.participants.filterNot { it.id == participantId }
            .mapIndexed { index, participant -> participant.copy(colorIndex = index) }
        val payerId = state.payerId?.takeIf { id -> participants.any { it.id == id } } ?: participants.firstOrNull()?.id
        val restoredSelf = if (removed?.source == ParticipantSource.SELF && removed.linkedUserId != null) {
            SocialPersonSuggestionUiState(
                userId = removed.linkedUserId,
                name = removed.name,
                username = "",
                avatarUrl = null,
                relationshipState = RelationshipState.SELF,
            )
        } else {
            state.selfSuggestion
        }
        return state.copy(
            participants = participants,
            payerId = payerId,
            selfSuggestion = restoredSelf,
            savedSuggestions = savedNames().toSuggestions(participants, state.participantNameInput),
        ).filterSocialSuggestions(state.participantNameInput)
    }

    private fun ChoosePeopleUiState.filterSocialSuggestions(query: String): ChoosePeopleUiState {
        val normalized = query.trim()
        val selectedUserIds = participants.mapNotNullTo(mutableSetOf()) { it.linkedUserId }
        val filtered = allFriendSuggestions.filter { suggestion ->
            suggestion.userId !in selectedUserIds &&
                (normalized.isBlank() || suggestion.name.contains(normalized, true) || suggestion.username.contains(normalized, true))
        }
        return copy(
            recentFriendSuggestions = filtered.filter { it.lastUsedAtEpochMillis != null },
            otherFriendSuggestions = filtered.filter { it.lastUsedAtEpochMillis == null },
        )
    }

    private fun List<String>.toSuggestions(
        participants: List<ChoosePeopleParticipantUiState>,
        query: String,
    ): List<SavedParticipantSuggestionUiState> {
        val normalizedQuery = query.trim()
        return map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(String::lowercase)
            .filterNot { name ->
                participants.any {
                    it.source == ParticipantSource.SAVED_LOCAL_NAME && it.name.equals(name, ignoreCase = true)
                }
            }
            .filter { name -> normalizedQuery.isBlank() || name.contains(normalizedQuery, ignoreCase = true) }
            .mapIndexed { index, name -> SavedParticipantSuggestionUiState(name, participants.size + index) }
    }

    private suspend fun savedNames(): List<String> = savedParticipantRepository.getSavedParticipantNames()
        .map { it.value.trim() }
        .filter(String::isNotBlank)

    private fun Set<ParticipantValidationError>.toFieldErrors(): Map<String, String> = associate { error ->
        when (error) {
            ParticipantValidationError.TooFewParticipants -> "participants" to "Add at least two people."
            ParticipantValidationError.BlankParticipantName -> "participants" to "Each person needs a name."
            ParticipantValidationError.DuplicateParticipantId -> "participants" to "Participant ids must be unique."
            ParticipantValidationError.PayerNotFound -> "payer" to "Choose who paid."
        }
    }

    private fun Participant.toUi(colorIndex: Int) = ChoosePeopleParticipantUiState(
        id = id.value,
        name = name,
        colorIndex = colorIndex,
        linkedUserId = linkedUserId?.value,
        source = source,
    )

    private fun Friend.toSuggestion() = SocialPersonSuggestionUiState(
        userId = profile.userId.value,
        name = profile.displayName,
        username = profile.username.value,
        avatarUrl = profile.avatarUrl,
        relationshipState = RelationshipState.FRIEND,
        lastUsedAtEpochMillis = lastUsedAtEpochMillis,
    )

    private fun SocialPersonSuggestionUiState.toFriend() = Friend(
        profile = com.dps.setry.domain.social.api.PublicUserProfile(
            userId = UserId(userId),
            username = requireNotNull(Username.parse(username)),
            displayName = name,
            avatarUrl = avatarUrl,
            relationshipState = RelationshipState.FRIEND,
        ),
        friendshipCreatedAtEpochMillis = 0,
        lastUsedAtEpochMillis = lastUsedAtEpochMillis,
    )

    /** Friends are linked as friends; other members only through the group. */
    private fun ExpenseGroupPerson.toParticipant(colorIndex: Int) = ChoosePeopleParticipantUiState(
        id = newParticipantId(),
        name = name,
        colorIndex = colorIndex,
        linkedUserId = userId,
        source = if (isFriend) ParticipantSource.FRIEND else ParticipantSource.GROUP_MEMBER,
    )

    private fun SocialPersonSuggestionUiState.toSelfParticipant(colorIndex: Int) = ChoosePeopleParticipantUiState(
        id = newParticipantId(),
        name = name,
        colorIndex = colorIndex,
        linkedUserId = userId,
        source = ParticipantSource.SELF,
    )

    private fun AccountSessionState.toSocialContext(friends: List<Friend>): ChoosePeopleSocialContext = when (this) {
        is AccountSessionState.Ready -> account.takeIf { it.state == AccountState.Active }?.let { account ->
            ChoosePeopleSocialContext(
                ownerUserId = UserId(account.id.value),
                self = account.profile?.let { profile ->
                    SocialPersonSuggestionUiState(
                        userId = account.id.value,
                        name = profile.displayName,
                        username = profile.username.value,
                        avatarUrl = null,
                        relationshipState = RelationshipState.SELF,
                    )
                },
                friends = friends,
            )
        } ?: ChoosePeopleSocialContext()
        is AccountSessionState.Offline -> account.takeIf { it.state == AccountState.Active }?.let { account ->
            ChoosePeopleSocialContext(
                ownerUserId = UserId(account.id.value),
                self = account.profile?.let { profile ->
                    SocialPersonSuggestionUiState(
                        userId = account.id.value,
                        name = profile.displayName,
                        username = profile.username.value,
                        avatarUrl = null,
                        relationshipState = RelationshipState.SELF,
                    )
                },
                friends = friends,
                offline = true,
            )
        } ?: ChoosePeopleSocialContext(offline = true)
        else -> ChoosePeopleSocialContext()
    }

    private fun SocialFailure.toSearchMessage(): String = when (this) {
        SocialFailure.Offline -> "Remote username search is unavailable offline. Cached people are still available."
        is SocialFailure.RateLimited -> "Username search is temporarily limited. Try again later."
        else -> "Could not search Split Pay right now. Cached people are still available."
    }

    private fun SocialFailure.toMutationMessage(): String = when (this) {
        SocialFailure.Offline -> "Connect to the internet to send a friend request."
        SocialFailure.RequestCooldown -> "A new friend request cannot be sent yet."
        SocialFailure.FriendLimitReached -> "The friend safety limit has been reached."
        is SocialFailure.RateLimited -> "Friend requests are temporarily limited. Try again later."
        else -> "Could not send the friend request."
    }

    private companion object {
        const val MISSING_PAYER_ID = "missing-payer"
        fun newParticipantId(): String = "participant-${UUID.randomUUID()}"
    }
}

data class ChoosePeopleSocialContext(
    val ownerUserId: UserId? = null,
    val self: SocialPersonSuggestionUiState? = null,
    val friends: List<Friend> = emptyList(),
    val offline: Boolean = false,
)

sealed interface SaveChoosePeopleResult {
    data object Saved : SaveChoosePeopleResult
    data object MissingDraft : SaveChoosePeopleResult
    data class Invalid(val fieldErrors: Map<String, String>) : SaveChoosePeopleResult
}
