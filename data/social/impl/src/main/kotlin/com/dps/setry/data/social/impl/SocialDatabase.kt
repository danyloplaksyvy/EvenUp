package com.dps.setry.data.social.impl

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.dps.setry.core.model.UserId
import com.dps.setry.data.social.api.SocialCacheLifecycle
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

internal enum class SocialCollection {
    FRIENDS,
    INCOMING_REQUESTS,
    OUTGOING_REQUESTS,
    BLOCKED_USERS,
}

@Entity(
    tableName = "social_friends",
    primaryKeys = ["ownerUserId", "friendUserId"],
    indices = [
        Index(value = ["ownerUserId", "lastUsedAtEpochMillis", "displayName"]),
        Index(value = ["ownerUserId", "username"]),
    ],
)
internal data class FriendEntity(
    val ownerUserId: String,
    val friendUserId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val friendshipCreatedAtEpochMillis: Long,
    val lastUsedAtEpochMillis: Long?,
)

@Entity(
    tableName = "social_friend_requests",
    primaryKeys = ["ownerUserId", "requestId"],
    indices = [
        Index(value = ["ownerUserId", "direction", "createdAtEpochMillis"]),
        Index(value = ["ownerUserId", "otherUserId"]),
    ],
)
internal data class FriendRequestEntity(
    val ownerUserId: String,
    val requestId: String,
    val direction: String,
    val otherUserId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)

@Entity(
    tableName = "social_blocked_users",
    primaryKeys = ["ownerUserId", "blockedUserId"],
    indices = [Index(value = ["ownerUserId", "blockedAtEpochMillis"])],
)
internal data class BlockedUserEntity(
    val ownerUserId: String,
    val blockedUserId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val blockedAtEpochMillis: Long,
)

@Entity(
    tableName = "social_sync_state",
    primaryKeys = ["ownerUserId", "collection"],
)
internal data class SocialSyncStateEntity(
    val ownerUserId: String,
    val collection: String,
    val nextCursor: String?,
    val syncedAtEpochMillis: Long,
    val exactCount: Int? = null,
)

@Entity(tableName = "social_cache_session")
internal data class SocialCacheSessionEntity(
    @PrimaryKey val singletonId: Int = 1,
    val activeAccountId: String?,
    val lastAccountId: String?,
)

@Dao
internal interface SocialDao {
    @Query(
        """SELECT * FROM social_friends WHERE ownerUserId = :ownerUserId
           ORDER BY (lastUsedAtEpochMillis IS NOT NULL) DESC, lastUsedAtEpochMillis DESC,
                    displayName COLLATE NOCASE ASC, friendUserId ASC""",
    )
    fun observeFriends(ownerUserId: String): Flow<List<FriendEntity>>

    @Query(
        """SELECT * FROM social_friends WHERE ownerUserId = :ownerUserId
           AND (displayName LIKE '%' || :escapedQuery || '%' ESCAPE '\\'
                OR username LIKE '%' || :escapedQuery || '%' ESCAPE '\\')
           ORDER BY (lastUsedAtEpochMillis IS NOT NULL) DESC, lastUsedAtEpochMillis DESC,
                    displayName COLLATE NOCASE ASC, friendUserId ASC""",
    )
    fun searchFriends(ownerUserId: String, escapedQuery: String): Flow<List<FriendEntity>>

    @Query(
        """SELECT * FROM social_friend_requests WHERE ownerUserId = :ownerUserId AND direction = :direction
           ORDER BY createdAtEpochMillis DESC, requestId DESC""",
    )
    fun observeRequests(ownerUserId: String, direction: String): Flow<List<FriendRequestEntity>>

    @Query(
        """SELECT COALESCE(
             (SELECT exactCount FROM social_sync_state
              WHERE ownerUserId = :ownerUserId AND collection = 'INCOMING_REQUESTS'),
             (SELECT COUNT(*) FROM social_friend_requests
              WHERE ownerUserId = :ownerUserId AND direction = 'INCOMING')
           )""",
    )
    fun observeIncomingCount(ownerUserId: String): Flow<Int>

    @Query(
        """SELECT * FROM social_blocked_users WHERE ownerUserId = :ownerUserId
           ORDER BY blockedAtEpochMillis DESC, blockedUserId DESC""",
    )
    fun observeBlockedUsers(ownerUserId: String): Flow<List<BlockedUserEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFriends(items: List<FriendEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequests(items: List<FriendRequestEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedUsers(items: List<BlockedUserEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeSyncState(state: SocialSyncStateEntity)

    @Query("SELECT * FROM social_sync_state WHERE ownerUserId = :ownerUserId AND collection = :collection")
    suspend fun readSyncState(ownerUserId: String, collection: String): SocialSyncStateEntity?

    @Query("DELETE FROM social_friends WHERE ownerUserId = :ownerUserId")
    suspend fun deleteFriends(ownerUserId: String)

    @Query("DELETE FROM social_friend_requests WHERE ownerUserId = :ownerUserId AND direction = :direction")
    suspend fun deleteRequests(ownerUserId: String, direction: String)

    @Query("DELETE FROM social_blocked_users WHERE ownerUserId = :ownerUserId")
    suspend fun deleteBlockedUsers(ownerUserId: String)

    @Query("DELETE FROM social_friends WHERE ownerUserId = :ownerUserId AND friendUserId = :friendUserId")
    suspend fun deleteFriend(ownerUserId: String, friendUserId: String)

    @Query("DELETE FROM social_friend_requests WHERE ownerUserId = :ownerUserId AND requestId = :requestId")
    suspend fun deleteRequest(ownerUserId: String, requestId: String)

    @Query("DELETE FROM social_blocked_users WHERE ownerUserId = :ownerUserId AND blockedUserId = :userId")
    suspend fun deleteBlockedUser(ownerUserId: String, userId: String)

    @Query("DELETE FROM social_friends WHERE ownerUserId = :ownerUserId")
    suspend fun clearAccountFriends(ownerUserId: String)

    @Query("DELETE FROM social_friend_requests WHERE ownerUserId = :ownerUserId")
    suspend fun clearAccountRequests(ownerUserId: String)

    @Query("DELETE FROM social_blocked_users WHERE ownerUserId = :ownerUserId")
    suspend fun clearAccountBlocks(ownerUserId: String)

    @Query("DELETE FROM social_sync_state WHERE ownerUserId = :ownerUserId")
    suspend fun clearAccountSync(ownerUserId: String)

    @Query("SELECT * FROM social_cache_session WHERE singletonId = 1")
    suspend fun readSession(): SocialCacheSessionEntity?

    @Query("SELECT * FROM social_cache_session WHERE singletonId = 1")
    fun observeSession(): Flow<SocialCacheSessionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeSession(session: SocialCacheSessionEntity)

    @Transaction
    suspend fun replaceFriends(
        ownerUserId: String,
        items: List<FriendEntity>,
        syncState: SocialSyncStateEntity,
    ) {
        deleteFriends(ownerUserId)
        insertFriends(items)
        writeSyncState(syncState)
    }

    @Transaction
    suspend fun replaceRequests(
        ownerUserId: String,
        direction: String,
        items: List<FriendRequestEntity>,
        syncState: SocialSyncStateEntity,
    ) {
        deleteRequests(ownerUserId, direction)
        insertRequests(items)
        writeSyncState(syncState)
    }

    @Transaction
    suspend fun replaceBlockedUsers(
        ownerUserId: String,
        items: List<BlockedUserEntity>,
        syncState: SocialSyncStateEntity,
    ) {
        deleteBlockedUsers(ownerUserId)
        insertBlockedUsers(items)
        writeSyncState(syncState)
    }

    @Transaction
    suspend fun clearAccount(ownerUserId: String) {
        clearAccountFriends(ownerUserId)
        clearAccountRequests(ownerUserId)
        clearAccountBlocks(ownerUserId)
        clearAccountSync(ownerUserId)
    }

    @Transaction
    suspend fun activate(accountId: String) {
        val previous = readSession()?.lastAccountId
        if (previous != null && previous != accountId) clearAccount(previous)
        writeSession(SocialCacheSessionEntity(activeAccountId = accountId, lastAccountId = accountId))
    }

    @Transaction
    suspend fun lockAndClear() {
        readSession()?.lastAccountId?.let { clearAccount(it) }
        writeSession(SocialCacheSessionEntity(activeAccountId = null, lastAccountId = null))
    }
}

@Database(
    entities = [
        FriendEntity::class,
        FriendRequestEntity::class,
        BlockedUserEntity::class,
        SocialSyncStateEntity::class,
        SocialCacheSessionEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
internal abstract class SocialDatabase : RoomDatabase() {
    abstract fun socialDao(): SocialDao
}

object SocialDatabaseFactory {
    fun create(context: Context): RoomSocialStore {
        val database = Room.databaseBuilder(
            context.applicationContext,
            SocialDatabase::class.java,
            "setry_social_cache.db",
        ).build()
        return RoomSocialStore(database.socialDao())
    }
}

class RoomSocialStore internal constructor(
    private val dao: SocialDao,
) : SocialCacheLifecycle {
    internal fun observeFriends(ownerUserId: UserId): Flow<List<Friend>> =
        gated(ownerUserId, dao.observeFriends(ownerUserId.value), emptyList()) { rows ->
            rows.map(FriendEntity::toDomain)
        }

    internal fun searchFriends(ownerUserId: UserId, query: String): Flow<List<Friend>> =
        gated(ownerUserId, dao.searchFriends(ownerUserId.value, query.escapeLike()), emptyList()) { rows ->
            rows.map(FriendEntity::toDomain)
        }

    internal fun observeRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
    ): Flow<List<FriendRequest>> = gated(
        ownerUserId,
        dao.observeRequests(ownerUserId.value, direction.name),
        emptyList(),
    ) { rows -> rows.map(FriendRequestEntity::toDomain) }

    internal fun observeIncomingCount(ownerUserId: UserId): Flow<Int> =
        gated(ownerUserId, dao.observeIncomingCount(ownerUserId.value), 0) { it }

    internal fun observeBlockedUsers(ownerUserId: UserId): Flow<List<BlockedUser>> =
        gated(ownerUserId, dao.observeBlockedUsers(ownerUserId.value), emptyList()) { rows ->
            rows.map(BlockedUserEntity::toDomain)
        }

    internal suspend fun writeFriends(ownerUserId: UserId, page: CachedPage<Friend>, replace: Boolean) {
        requireActive(ownerUserId)
        val entities = page.items.map { it.toEntity(ownerUserId) }
        val sync = page.toSync(ownerUserId, SocialCollection.FRIENDS)
        if (replace) dao.replaceFriends(ownerUserId.value, entities, sync)
        else {
            dao.insertFriends(entities)
            dao.writeSyncState(sync)
        }
    }

    internal suspend fun writeRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
        page: CachedPage<FriendRequest>,
        replace: Boolean,
    ) {
        requireActive(ownerUserId)
        val collection = if (direction == FriendRequestDirection.INCOMING) {
            SocialCollection.INCOMING_REQUESTS
        } else {
            SocialCollection.OUTGOING_REQUESTS
        }
        val entities = page.items.map { it.toEntity(ownerUserId) }
        val sync = page.toSync(ownerUserId, collection)
        if (replace) dao.replaceRequests(ownerUserId.value, direction.name, entities, sync)
        else {
            dao.insertRequests(entities)
            dao.writeSyncState(sync)
        }
    }

    internal suspend fun writeBlockedUsers(ownerUserId: UserId, page: CachedPage<BlockedUser>, replace: Boolean) {
        requireActive(ownerUserId)
        val entities = page.items.map { it.toEntity(ownerUserId) }
        val sync = page.toSync(ownerUserId, SocialCollection.BLOCKED_USERS)
        if (replace) dao.replaceBlockedUsers(ownerUserId.value, entities, sync)
        else {
            dao.insertBlockedUsers(entities)
            dao.writeSyncState(sync)
        }
    }

    internal suspend fun nextCursor(ownerUserId: UserId, collection: SocialCollection): String? {
        requireActive(ownerUserId)
        return dao.readSyncState(ownerUserId.value, collection.name)?.nextCursor
    }

    internal suspend fun removeFriend(userId: UserId) = activeOwner()?.let { dao.deleteFriend(it, userId.value) }
    internal suspend fun removeRequest(requestId: String) = activeOwner()?.let { dao.deleteRequest(it, requestId) }
    internal suspend fun removeBlockedUser(userId: UserId) = activeOwner()?.let { dao.deleteBlockedUser(it, userId.value) }

    override suspend fun replaceActiveAccount(accountId: String) = dao.activate(accountId)
    override suspend fun lock() = dao.lockAndClear()
    override suspend fun activeAccountId(): String? = activeOwner()
    override suspend fun lastAccountId(): String? = dao.readSession()?.lastAccountId
    override suspend fun clearAccount(accountId: String) {
        dao.clearAccount(accountId)
        val session = dao.readSession()
        if (session?.activeAccountId == accountId || session?.lastAccountId == accountId) {
            dao.writeSession(SocialCacheSessionEntity(activeAccountId = null, lastAccountId = null))
        }
    }

    private suspend fun activeOwner(): String? = dao.readSession()?.activeAccountId

    private suspend fun requireActive(ownerUserId: UserId) {
        check(activeOwner() == ownerUserId.value) { "Social cache is locked for this account." }
    }

    private fun <T, R> gated(
        ownerUserId: UserId,
        source: Flow<T>,
        lockedValue: R,
        transform: (T) -> R,
    ): Flow<R> =
        combine(dao.observeSession(), source) { session, value ->
            if (session?.activeAccountId == ownerUserId.value) transform(value) else lockedValue
        }
}

internal data class CachedPage<T>(
    val items: List<T>,
    val nextCursor: String?,
    val syncedAtEpochMillis: Long,
    val exactCount: Int? = null,
)

private fun <T> CachedPage<T>.toSync(ownerUserId: UserId, collection: SocialCollection) =
    SocialSyncStateEntity(ownerUserId.value, collection.name, nextCursor, syncedAtEpochMillis, exactCount)

private fun String.escapeLike(): String = replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

private fun FriendEntity.toDomain() = Friend(
    profile = PublicUserProfile(
        userId = UserId(friendUserId),
        username = requireNotNull(Username.parse(username)),
        displayName = displayName,
        avatarUrl = avatarUrl,
        relationshipState = RelationshipState.FRIEND,
    ),
    friendshipCreatedAtEpochMillis = friendshipCreatedAtEpochMillis,
    lastUsedAtEpochMillis = lastUsedAtEpochMillis,
)

private fun Friend.toEntity(ownerUserId: UserId) = FriendEntity(
    ownerUserId = ownerUserId.value,
    friendUserId = profile.userId.value,
    username = profile.username.value,
    displayName = profile.displayName,
    avatarUrl = profile.avatarUrl,
    friendshipCreatedAtEpochMillis = friendshipCreatedAtEpochMillis,
    lastUsedAtEpochMillis = lastUsedAtEpochMillis,
)

private fun FriendRequestEntity.toDomain() = FriendRequest(
    id = FriendRequestId(requestId),
    direction = FriendRequestDirection.valueOf(direction),
    profile = PublicUserProfile(
        userId = UserId(otherUserId),
        username = requireNotNull(Username.parse(username)),
        displayName = displayName,
        avatarUrl = avatarUrl,
        relationshipState = if (direction == FriendRequestDirection.INCOMING.name) {
            RelationshipState.INCOMING_PENDING
        } else {
            RelationshipState.OUTGOING_PENDING
        },
    ),
    createdAtEpochMillis = createdAtEpochMillis,
    expiresAtEpochMillis = expiresAtEpochMillis,
)

private fun FriendRequest.toEntity(ownerUserId: UserId) = FriendRequestEntity(
    ownerUserId = ownerUserId.value,
    requestId = id.value,
    direction = direction.name,
    otherUserId = profile.userId.value,
    username = profile.username.value,
    displayName = profile.displayName,
    avatarUrl = profile.avatarUrl,
    createdAtEpochMillis = createdAtEpochMillis,
    expiresAtEpochMillis = expiresAtEpochMillis,
)

private fun BlockedUserEntity.toDomain() = BlockedUser(
    profile = PublicUserProfile(
        userId = UserId(blockedUserId),
        username = requireNotNull(Username.parse(username)),
        displayName = displayName,
        avatarUrl = avatarUrl,
        relationshipState = RelationshipState.BLOCKED,
    ),
    blockedAtEpochMillis = blockedAtEpochMillis,
)

private fun BlockedUser.toEntity(ownerUserId: UserId) = BlockedUserEntity(
    ownerUserId = ownerUserId.value,
    blockedUserId = profile.userId.value,
    username = profile.username.value,
    displayName = profile.displayName,
    avatarUrl = profile.avatarUrl,
    blockedAtEpochMillis = blockedAtEpochMillis,
)
