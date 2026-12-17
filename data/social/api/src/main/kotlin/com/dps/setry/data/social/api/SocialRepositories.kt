package com.dps.setry.data.social.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendInvite
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.InviteToken
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.ResolvedFriendInvite
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.domain.social.api.SocialPage
import kotlinx.coroutines.flow.Flow

interface FriendsRepository {
    fun observeFriends(ownerUserId: UserId): Flow<List<Friend>>
    fun searchFriendsLocally(ownerUserId: UserId, query: String): Flow<List<Friend>>
    /** Reloads the first page; succeeds with true when the server has another page. */
    suspend fun refreshFriends(ownerUserId: UserId): SocialResult<Boolean>
    suspend fun loadNextFriends(ownerUserId: UserId): SocialResult<SocialPage<Friend>>
    suspend fun removeFriend(userId: UserId): SocialResult<Unit>
}

interface FriendRequestsRepository {
    fun observeRequests(ownerUserId: UserId, direction: FriendRequestDirection): Flow<List<FriendRequest>>
    fun observeIncomingCount(ownerUserId: UserId): Flow<Int>
    /** Reloads the first page of both directions and says which has another page. */
    suspend fun refreshRequests(ownerUserId: UserId): SocialResult<RequestPagesRefresh>
    suspend fun loadNextRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
    ): SocialResult<SocialPage<FriendRequest>>
    suspend fun sendRequest(userId: UserId): SocialResult<Unit>
    suspend fun acceptRequest(requestId: FriendRequestId): SocialResult<Unit>
    suspend fun declineRequest(requestId: FriendRequestId): SocialResult<Unit>
    suspend fun cancelRequest(requestId: FriendRequestId): SocialResult<Unit>
}

interface UserDiscoveryRepository {
    suspend fun searchExactUsername(username: Username): SocialResult<PublicUserProfile?>
}

interface PublicSocialAvatarRepository {
    suspend fun loadAvatar(userId: UserId): SocialResult<ByteArray?>
}

interface FriendInvitesRepository {
    suspend fun createInvite(): SocialResult<FriendInvite>
    suspend fun resolveInvite(token: InviteToken): SocialResult<ResolvedFriendInvite>
    suspend fun acceptInvite(token: InviteToken): SocialResult<Unit>
    suspend fun declineInvite(token: InviteToken): SocialResult<Unit>
}

interface BlockedUsersRepository {
    fun observeBlockedUsers(ownerUserId: UserId): Flow<List<BlockedUser>>
    suspend fun refreshBlockedUsers(ownerUserId: UserId): SocialResult<Boolean>
    suspend fun loadNextBlockedUsers(ownerUserId: UserId): SocialResult<SocialPage<BlockedUser>>
    suspend fun blockUser(userId: UserId): SocialResult<Unit>
    suspend fun unblockUser(userId: UserId): SocialResult<Unit>
}

interface SocialCacheLifecycle {
    suspend fun replaceActiveAccount(accountId: String)
    suspend fun lock()
    suspend fun activeAccountId(): String?
    suspend fun lastAccountId(): String?
    suspend fun clearAccount(accountId: String)
}

interface PendingFriendInviteRepository {
    suspend fun get(): InviteToken?
    suspend fun save(token: InviteToken)
    suspend fun clear()
    suspend fun wasInstallReferrerChecked(): Boolean
    suspend fun markInstallReferrerChecked()
}

interface FriendInviteInstallReferrer {
    suspend fun restoreToken(): InviteToken?
}

/** In-memory handoff from Friend Profile to the next Choose People screen. */
interface PendingExpenseFriendSelection {
    suspend fun select(userId: UserId)
    suspend fun consume(): UserId?
    suspend fun clear()
}

/** Whether each request direction has another page after a refresh. */
data class RequestPagesRefresh(val hasMoreIncoming: Boolean, val hasMoreOutgoing: Boolean)
