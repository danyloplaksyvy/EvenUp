package com.dps.setry.domain.social.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import kotlinx.coroutines.flow.Flow

interface ObserveFriendsUseCase {
    operator fun invoke(ownerUserId: UserId): Flow<List<Friend>>
}

interface SearchFriendsLocallyUseCase {
    operator fun invoke(ownerUserId: UserId, query: String): Flow<List<Friend>>
}

interface SearchUserByUsernameUseCase {
    suspend operator fun invoke(username: String): SocialResult<PublicUserProfile?>
}

interface ObserveFriendRequestsUseCase {
    operator fun invoke(ownerUserId: UserId, direction: FriendRequestDirection): Flow<List<FriendRequest>>
    fun observeIncomingCount(ownerUserId: UserId): Flow<Int>
}

interface SendFriendRequestUseCase {
    suspend operator fun invoke(userId: UserId): SocialResult<Unit>
}

interface AcceptFriendRequestUseCase {
    suspend operator fun invoke(requestId: FriendRequestId): SocialResult<Unit>
}

interface DeclineFriendRequestUseCase {
    suspend operator fun invoke(requestId: FriendRequestId): SocialResult<Unit>
}

interface CancelFriendRequestUseCase {
    suspend operator fun invoke(requestId: FriendRequestId): SocialResult<Unit>
}

interface RemoveFriendUseCase {
    suspend operator fun invoke(userId: UserId): SocialResult<Unit>
}

interface ObserveBlockedUsersUseCase {
    operator fun invoke(ownerUserId: UserId): Flow<List<BlockedUser>>
}

interface BlockUserUseCase {
    suspend operator fun invoke(userId: UserId): SocialResult<Unit>
}

interface UnblockUserUseCase {
    suspend operator fun invoke(userId: UserId): SocialResult<Unit>
}

interface CreateFriendInviteUseCase {
    suspend operator fun invoke(): SocialResult<FriendInvite>
}

interface ResolveFriendInviteUseCase {
    suspend operator fun invoke(token: InviteToken): SocialResult<ResolvedFriendInvite>
}

interface AcceptFriendInviteUseCase {
    suspend operator fun invoke(token: InviteToken): SocialResult<Unit>
}

interface DeclineFriendInviteUseCase {
    suspend operator fun invoke(token: InviteToken): SocialResult<Unit>
}

interface RefreshFriendsUseCase {
    suspend operator fun invoke(ownerUserId: UserId): SocialResult<SocialRefresh>
}

/** After a refresh: which Friends lists have another page on the server. */
data class SocialRefresh(
    val hasMoreFriends: Boolean = false,
    val hasMoreIncomingRequests: Boolean = false,
    val hasMoreOutgoingRequests: Boolean = false,
    val hasMoreBlockedUsers: Boolean = false,
)

interface LoadNextFriendsUseCase {
    suspend operator fun invoke(ownerUserId: UserId): SocialResult<SocialPage<Friend>>
}

interface LoadNextFriendRequestsUseCase {
    suspend operator fun invoke(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
    ): SocialResult<SocialPage<FriendRequest>>
}

interface LoadNextBlockedUsersUseCase {
    suspend operator fun invoke(ownerUserId: UserId): SocialResult<SocialPage<BlockedUser>>
}

data class SelectFriendForExpenseCommand(
    val participantId: ParticipantId,
    val friend: Friend,
    val creationOrder: Int,
)

interface SelectFriendForExpenseUseCase {
    operator fun invoke(command: SelectFriendForExpenseCommand): Participant
}

interface ConvertLinkedParticipantsToGuestsUseCase {
    operator fun invoke(
        participants: List<Participant>,
        participantIds: Set<ParticipantId>,
    ): List<Participant>
}
