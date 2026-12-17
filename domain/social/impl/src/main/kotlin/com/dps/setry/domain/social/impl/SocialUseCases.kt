package com.dps.setry.domain.social.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.social.api.BlockedUsersRepository
import com.dps.setry.data.social.api.FriendInvitesRepository
import com.dps.setry.data.social.api.FriendRequestsRepository
import com.dps.setry.data.social.api.FriendsRepository
import com.dps.setry.data.social.api.UserDiscoveryRepository
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.social.api.AcceptFriendInviteUseCase
import com.dps.setry.domain.social.api.AcceptFriendRequestUseCase
import com.dps.setry.domain.social.api.BlockUserUseCase
import com.dps.setry.domain.social.api.CancelFriendRequestUseCase
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendRequestUseCase
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.ObserveBlockedUsersUseCase
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendRequestsUseCase
import com.dps.setry.domain.social.api.LoadNextBlockedUsersUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RemoveFriendUseCase
import com.dps.setry.domain.social.api.ResolveFriendInviteUseCase
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseCommand
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialRefresh
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.domain.social.api.UnblockUserUseCase
import javax.inject.Inject

class DefaultObserveFriendsUseCase @Inject constructor(
    private val repository: FriendsRepository,
) : ObserveFriendsUseCase {
    override fun invoke(ownerUserId: UserId) = repository.observeFriends(ownerUserId)
}

class DefaultSearchFriendsLocallyUseCase @Inject constructor(
    private val repository: FriendsRepository,
) : SearchFriendsLocallyUseCase {
    override fun invoke(ownerUserId: UserId, query: String) =
        repository.searchFriendsLocally(ownerUserId, query.trim())
}

class DefaultSearchUserByUsernameUseCase @Inject constructor(
    private val repository: UserDiscoveryRepository,
) : SearchUserByUsernameUseCase {
    override suspend fun invoke(username: String) = Username.parse(username)
        ?.let { repository.searchExactUsername(it) }
        ?: SocialResult.Failure(SocialFailure.InvalidInput)
}

class DefaultObserveFriendRequestsUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : ObserveFriendRequestsUseCase {
    override fun invoke(ownerUserId: UserId, direction: FriendRequestDirection) =
        repository.observeRequests(ownerUserId, direction)

    override fun observeIncomingCount(ownerUserId: UserId) = repository.observeIncomingCount(ownerUserId)
}

class DefaultSendFriendRequestUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : SendFriendRequestUseCase {
    override suspend fun invoke(userId: UserId) = repository.sendRequest(userId)
}

class DefaultAcceptFriendRequestUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : AcceptFriendRequestUseCase {
    override suspend fun invoke(requestId: com.dps.setry.domain.social.api.FriendRequestId) =
        repository.acceptRequest(requestId)
}

class DefaultDeclineFriendRequestUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : DeclineFriendRequestUseCase {
    override suspend fun invoke(requestId: com.dps.setry.domain.social.api.FriendRequestId) =
        repository.declineRequest(requestId)
}

class DefaultCancelFriendRequestUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : CancelFriendRequestUseCase {
    override suspend fun invoke(requestId: com.dps.setry.domain.social.api.FriendRequestId) =
        repository.cancelRequest(requestId)
}

class DefaultRemoveFriendUseCase @Inject constructor(
    private val repository: FriendsRepository,
) : RemoveFriendUseCase {
    override suspend fun invoke(userId: UserId) = repository.removeFriend(userId)
}

class DefaultObserveBlockedUsersUseCase @Inject constructor(
    private val repository: BlockedUsersRepository,
) : ObserveBlockedUsersUseCase {
    override fun invoke(ownerUserId: UserId) = repository.observeBlockedUsers(ownerUserId)
}

class DefaultBlockUserUseCase @Inject constructor(
    private val repository: BlockedUsersRepository,
) : BlockUserUseCase {
    override suspend fun invoke(userId: UserId) = repository.blockUser(userId)
}

class DefaultUnblockUserUseCase @Inject constructor(
    private val repository: BlockedUsersRepository,
) : UnblockUserUseCase {
    override suspend fun invoke(userId: UserId) = repository.unblockUser(userId)
}

class DefaultCreateFriendInviteUseCase @Inject constructor(
    private val repository: FriendInvitesRepository,
) : CreateFriendInviteUseCase {
    override suspend fun invoke() = repository.createInvite()
}

class DefaultResolveFriendInviteUseCase @Inject constructor(
    private val repository: FriendInvitesRepository,
) : ResolveFriendInviteUseCase {
    override suspend fun invoke(token: com.dps.setry.domain.social.api.InviteToken) = repository.resolveInvite(token)
}

class DefaultAcceptFriendInviteUseCase @Inject constructor(
    private val repository: FriendInvitesRepository,
) : AcceptFriendInviteUseCase {
    override suspend fun invoke(token: com.dps.setry.domain.social.api.InviteToken) = repository.acceptInvite(token)
}

class DefaultDeclineFriendInviteUseCase @Inject constructor(
    private val repository: FriendInvitesRepository,
) : DeclineFriendInviteUseCase {
    override suspend fun invoke(token: com.dps.setry.domain.social.api.InviteToken) = repository.declineInvite(token)
}

class DefaultRefreshFriendsUseCase @Inject constructor(
    private val friendsRepository: FriendsRepository,
    private val requestsRepository: FriendRequestsRepository,
    private val blockedUsersRepository: BlockedUsersRepository,
) : RefreshFriendsUseCase {
    override suspend fun invoke(ownerUserId: UserId): SocialResult<SocialRefresh> {
        val friends = friendsRepository.refreshFriends(ownerUserId)
        val requests = requestsRepository.refreshRequests(ownerUserId)
        val blocked = blockedUsersRepository.refreshBlockedUsers(ownerUserId)
        listOf(friends, requests, blocked).firstOrNull { it is SocialResult.Failure }?.let {
            return it as SocialResult.Failure
        }
        val pages = (requests as SocialResult.Success).value
        return SocialResult.Success(
            SocialRefresh(
                hasMoreFriends = (friends as SocialResult.Success).value,
                hasMoreIncomingRequests = pages.hasMoreIncoming,
                hasMoreOutgoingRequests = pages.hasMoreOutgoing,
                hasMoreBlockedUsers = (blocked as SocialResult.Success).value,
            ),
        )
    }
}

class DefaultLoadNextFriendsUseCase @Inject constructor(
    private val repository: FriendsRepository,
) : LoadNextFriendsUseCase {
    override suspend fun invoke(ownerUserId: UserId) = repository.loadNextFriends(ownerUserId)
}

class DefaultLoadNextFriendRequestsUseCase @Inject constructor(
    private val repository: FriendRequestsRepository,
) : LoadNextFriendRequestsUseCase {
    override suspend fun invoke(ownerUserId: UserId, direction: FriendRequestDirection) =
        repository.loadNextRequests(ownerUserId, direction)
}

class DefaultLoadNextBlockedUsersUseCase @Inject constructor(
    private val repository: BlockedUsersRepository,
) : LoadNextBlockedUsersUseCase {
    override suspend fun invoke(ownerUserId: UserId) = repository.loadNextBlockedUsers(ownerUserId)
}

class DefaultSelectFriendForExpenseUseCase @Inject constructor() : SelectFriendForExpenseUseCase {
    override fun invoke(command: SelectFriendForExpenseCommand) = Participant(
        id = command.participantId,
        displayNameSnapshot = command.friend.profile.displayName,
        creationOrder = command.creationOrder,
        linkedUserId = command.friend.profile.userId,
        source = ParticipantSource.FRIEND,
    )
}

class DefaultConvertLinkedParticipantsToGuestsUseCase @Inject constructor() :
    ConvertLinkedParticipantsToGuestsUseCase {
    override fun invoke(
        participants: List<Participant>,
        participantIds: Set<com.dps.setry.domain.participant.api.ParticipantId>,
    ): List<Participant> = participants.map { participant ->
        if (
            participant.id in participantIds &&
            participant.source in setOf(ParticipantSource.SELF, ParticipantSource.FRIEND)
        ) {
            participant.copy(
                linkedUserId = null,
                source = ParticipantSource.REGISTERED_GUEST,
            )
        } else {
            participant
        }
    }
}
