package com.dps.setry.data.social.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomSocialStoreTest {
    @Test
    fun `owner-scoped friends disappear after account switch`() = runBlocking {
        val dao = FakeSocialDao()
        val store = RoomSocialStore(dao)
        val ownerA = UserId("account-a")
        store.replaceActiveAccount(ownerA.value)
        store.writeFriends(
            ownerA,
            CachedPage(listOf(friend("friend-a")), null, syncedAtEpochMillis = 10L),
            replace = true,
        )

        assertEquals(listOf("friend-a"), store.observeFriends(ownerA).first().map { it.profile.userId.value })

        store.replaceActiveAccount("account-b")

        assertEquals(emptyList<Friend>(), store.observeFriends(ownerA).first())
        assertEquals(emptyList<FriendEntity>(), dao.friendsFor(ownerA.value))
    }

    @Test
    fun `lock clears last owner and refuses stale writes`() = runBlocking {
        val dao = FakeSocialDao()
        val store = RoomSocialStore(dao)
        val owner = UserId("account-a")
        store.replaceActiveAccount(owner.value)
        store.writeFriends(owner, CachedPage(listOf(friend("friend-a")), null, 10L), replace = true)

        store.lock()

        assertNull(store.activeAccountId())
        assertEquals(emptyList<FriendEntity>(), dao.friendsFor(owner.value))
        assertTrue(
            runCatching {
                store.writeFriends(owner, CachedPage(listOf(friend("friend-a")), null, 20L), replace = true)
            }.isFailure,
        )
    }

    @Test
    fun `account switch clears friends requests blocks and cursors for previous owner`() = runBlocking {
        val dao = FakeSocialDao()
        val store = RoomSocialStore(dao)
        val ownerA = UserId("account-a")
        store.replaceActiveAccount(ownerA.value)
        store.writeFriends(ownerA, CachedPage(listOf(friend("friend-a")), "friends-cursor", 10L), true)
        store.writeRequests(
            ownerA,
            FriendRequestDirection.INCOMING,
            CachedPage(listOf(request("request-a")), "requests-cursor", 11L, exactCount = 1),
            true,
        )
        store.writeBlockedUsers(
            ownerA,
            CachedPage(listOf(blocked("blocked-a")), "blocks-cursor", 12L),
            true,
        )

        store.replaceActiveAccount("account-b")

        assertTrue(dao.friendsFor(ownerA.value).isEmpty())
        assertTrue(dao.requestsFor(ownerA.value, FriendRequestDirection.INCOMING.name).isEmpty())
        assertTrue(dao.blocksFor(ownerA.value).isEmpty())
        SocialCollection.entries.forEach { collection ->
            assertNull(dao.syncFor(ownerA.value, collection.name))
        }
        assertEquals(0, store.observeIncomingCount(ownerA).first())
    }

    private fun friend(id: String) = Friend(
        profile = PublicUserProfile(
            userId = UserId(id),
            username = requireNotNull(Username.parse("${id.replace('-', '_')}_user")),
            displayName = "Friend $id",
            avatarUrl = null,
            relationshipState = RelationshipState.FRIEND,
        ),
        friendshipCreatedAtEpochMillis = 1L,
        lastUsedAtEpochMillis = null,
    )

    private fun request(id: String) = FriendRequest(
        id = FriendRequestId(id),
        direction = FriendRequestDirection.INCOMING,
        profile = friend("friend-$id").profile,
        createdAtEpochMillis = 1L,
        expiresAtEpochMillis = 2L,
    )

    private fun blocked(id: String) = BlockedUser(
        profile = friend(id).profile.copy(relationshipState = RelationshipState.BLOCKED),
        blockedAtEpochMillis = 1L,
    )

    private class FakeSocialDao : SocialDao {
        private val friendFlows = mutableMapOf<String, MutableStateFlow<List<FriendEntity>>>()
        private val requestFlows = mutableMapOf<Pair<String, String>, MutableStateFlow<List<FriendRequestEntity>>>()
        private val blockedFlows = mutableMapOf<String, MutableStateFlow<List<BlockedUserEntity>>>()
        private val sync = mutableMapOf<Pair<String, String>, SocialSyncStateEntity>()
        private val session = MutableStateFlow<SocialCacheSessionEntity?>(null)

        fun friendsFor(owner: String): List<FriendEntity> = friendFlow(owner).value
        fun requestsFor(owner: String, direction: String): List<FriendRequestEntity> =
            requestFlow(owner, direction).value
        fun blocksFor(owner: String): List<BlockedUserEntity> = blockedFlow(owner).value
        fun syncFor(owner: String, collection: String): SocialSyncStateEntity? = sync[owner to collection]

        override fun observeFriends(ownerUserId: String): Flow<List<FriendEntity>> = friendFlow(ownerUserId)

        override fun searchFriends(ownerUserId: String, escapedQuery: String): Flow<List<FriendEntity>> =
            friendFlow(ownerUserId)

        override fun observeRequests(
            ownerUserId: String,
            direction: String,
        ): Flow<List<FriendRequestEntity>> = requestFlow(ownerUserId, direction)

        override fun observeIncomingCount(ownerUserId: String): Flow<Int> =
            kotlinx.coroutines.flow.combine(
                requestFlow(ownerUserId, FriendRequestDirection.INCOMING.name),
                session,
            ) { requests, _ ->
                sync[ownerUserId to SocialCollection.INCOMING_REQUESTS.name]?.exactCount ?: requests.size
            }

        override fun observeBlockedUsers(ownerUserId: String): Flow<List<BlockedUserEntity>> = blockedFlow(ownerUserId)

        override suspend fun insertFriends(items: List<FriendEntity>) {
            items.groupBy(FriendEntity::ownerUserId).forEach { (owner, additions) ->
                val merged = (friendFlow(owner).value + additions).associateBy(FriendEntity::friendUserId).values.toList()
                friendFlow(owner).value = merged
            }
        }

        override suspend fun insertRequests(items: List<FriendRequestEntity>) {
            items.groupBy { it.ownerUserId to it.direction }.forEach { (key, additions) ->
                requestFlow(key.first, key.second).value =
                    (requestFlow(key.first, key.second).value + additions)
                        .associateBy(FriendRequestEntity::requestId).values.toList()
            }
        }
        override suspend fun insertBlockedUsers(items: List<BlockedUserEntity>) {
            items.groupBy(BlockedUserEntity::ownerUserId).forEach { (owner, additions) ->
                blockedFlow(owner).value = (blockedFlow(owner).value + additions)
                    .associateBy(BlockedUserEntity::blockedUserId).values.toList()
            }
        }

        override suspend fun writeSyncState(state: SocialSyncStateEntity) {
            sync[state.ownerUserId to state.collection] = state
        }

        override suspend fun readSyncState(ownerUserId: String, collection: String): SocialSyncStateEntity? =
            sync[ownerUserId to collection]

        override suspend fun deleteFriends(ownerUserId: String) {
            friendFlow(ownerUserId).value = emptyList()
        }

        override suspend fun deleteRequests(ownerUserId: String, direction: String) {
            requestFlow(ownerUserId, direction).value = emptyList()
        }
        override suspend fun deleteBlockedUsers(ownerUserId: String) {
            blockedFlow(ownerUserId).value = emptyList()
        }

        override suspend fun deleteFriend(ownerUserId: String, friendUserId: String) {
            friendFlow(ownerUserId).value = friendFlow(ownerUserId).value.filterNot {
                it.friendUserId == friendUserId
            }
        }

        override suspend fun deleteRequest(ownerUserId: String, requestId: String) {
            requestFlows.filterKeys { it.first == ownerUserId }.values.forEach { flow ->
                flow.value = flow.value.filterNot { it.requestId == requestId }
            }
        }
        override suspend fun deleteBlockedUser(ownerUserId: String, userId: String) {
            blockedFlow(ownerUserId).value = blockedFlow(ownerUserId).value.filterNot { it.blockedUserId == userId }
        }

        override suspend fun clearAccountFriends(ownerUserId: String) = deleteFriends(ownerUserId)
        override suspend fun clearAccountRequests(ownerUserId: String) {
            requestFlows.filterKeys { it.first == ownerUserId }.values.forEach { it.value = emptyList() }
        }
        override suspend fun clearAccountBlocks(ownerUserId: String) {
            blockedFlow(ownerUserId).value = emptyList()
        }

        override suspend fun clearAccountSync(ownerUserId: String) {
            sync.keys.removeAll { it.first == ownerUserId }
        }

        override suspend fun readSession(): SocialCacheSessionEntity? = session.value
        override fun observeSession(): Flow<SocialCacheSessionEntity?> = session
        override suspend fun writeSession(session: SocialCacheSessionEntity) {
            this.session.value = session
        }

        private fun friendFlow(owner: String): MutableStateFlow<List<FriendEntity>> =
            friendFlows.getOrPut(owner) { MutableStateFlow(emptyList()) }
        private fun requestFlow(owner: String, direction: String): MutableStateFlow<List<FriendRequestEntity>> =
            requestFlows.getOrPut(owner to direction) { MutableStateFlow(emptyList()) }
        private fun blockedFlow(owner: String): MutableStateFlow<List<BlockedUserEntity>> =
            blockedFlows.getOrPut(owner) { MutableStateFlow(emptyList()) }
    }
}
