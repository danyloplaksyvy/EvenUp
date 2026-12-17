package com.dps.setry.data.social.impl

import com.dps.setry.core.model.PickedCharacterDirectory
import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerBinaryResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.social.api.BlockedUsersRepository
import com.dps.setry.data.social.api.FriendInvitesRepository
import com.dps.setry.data.social.api.FriendRequestsRepository
import com.dps.setry.data.social.api.FriendsRepository
import com.dps.setry.data.social.api.RequestPagesRefresh
import com.dps.setry.data.social.api.UserDiscoveryRepository
import com.dps.setry.data.social.api.PublicSocialAvatarRepository
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendInvite
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.InviteToken
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.ResolvedFriendInvite
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialPage
import com.dps.setry.domain.social.api.SocialResult
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WorkerSocialRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val store: RoomSocialStore,
    private val enabled: Boolean,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
    private val idempotencyKey: () -> String = { "android-${UUID.randomUUID()}" },
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val characters: PickedCharacterDirectory = PickedCharacterDirectory.None,
) : FriendsRepository,
    FriendRequestsRepository,
    UserDiscoveryRepository,
    PublicSocialAvatarRepository,
    FriendInvitesRepository,
    BlockedUsersRepository {
    private val avatarCache = mutableMapOf<UserId, ByteArray>()
    private val missingAvatars = mutableSetOf<UserId>()
    private val friendsSync = Mutex()
    private val requestsSync = Mutex()
    private val blockedSync = Mutex()

    override fun observeFriends(ownerUserId: UserId): Flow<List<Friend>> = store.observeFriends(ownerUserId)

    override fun searchFriendsLocally(ownerUserId: UserId, query: String): Flow<List<Friend>> =
        if (query.isBlank()) store.observeFriends(ownerUserId) else store.searchFriends(ownerUserId, query.trim())

    override suspend fun refreshFriends(ownerUserId: UserId): SocialResult<Boolean> = friendsSync.withLock {
        fetchFriends(ownerUserId, cursor = null, replace = true).hasMore()
    }

    override suspend fun loadNextFriends(ownerUserId: UserId): SocialResult<SocialPage<Friend>> =
        friendsSync.withLock {
            val cursor = runCatching { store.nextCursor(ownerUserId, SocialCollection.FRIENDS) }
                .getOrElse { return@withLock SocialResult.Failure(SocialFailure.ActivationRequired) }
                ?: return@withLock SocialResult.Success(SocialPage(emptyList(), null))
            fetchFriends(ownerUserId, cursor, replace = false)
        }

    override suspend fun removeFriend(userId: UserId): SocialResult<Unit> = mutation(
        method = "DELETE",
        path = "/v2/friends/${userId.value}",
    ) {
        store.removeFriend(userId)
    }

    override fun observeRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
    ): Flow<List<FriendRequest>> = store.observeRequests(ownerUserId, direction)

    override fun observeIncomingCount(ownerUserId: UserId): Flow<Int> = store.observeIncomingCount(ownerUserId)

    override suspend fun refreshRequests(ownerUserId: UserId): SocialResult<RequestPagesRefresh> = requestsSync.withLock {
        val incoming = fetchRequests(ownerUserId, FriendRequestDirection.INCOMING, null, replace = true)
        if (incoming is SocialResult.Failure) return@withLock incoming
        when (val outgoing = fetchRequests(ownerUserId, FriendRequestDirection.OUTGOING, null, replace = true)) {
            is SocialResult.Failure -> outgoing
            is SocialResult.Success -> SocialResult.Success(
                RequestPagesRefresh(
                    hasMoreIncoming = (incoming as SocialResult.Success).value.nextCursor != null,
                    hasMoreOutgoing = outgoing.value.nextCursor != null,
                ),
            )
        }
    }

    override suspend fun loadNextRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
    ): SocialResult<SocialPage<FriendRequest>> = requestsSync.withLock {
        val collection = if (direction == FriendRequestDirection.INCOMING) {
            SocialCollection.INCOMING_REQUESTS
        } else {
            SocialCollection.OUTGOING_REQUESTS
        }
        val cursor = runCatching { store.nextCursor(ownerUserId, collection) }
            .getOrElse { return@withLock SocialResult.Failure(SocialFailure.ActivationRequired) }
            ?: return@withLock SocialResult.Success(SocialPage(emptyList(), null))
        fetchRequests(ownerUserId, direction, cursor, replace = false)
    }

    override suspend fun sendRequest(userId: UserId): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/friend-requests",
        body = json.encodeToString(SendRequestDto(userId.value)),
    ) { refreshActiveRequests() }

    override suspend fun acceptRequest(requestId: FriendRequestId): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/friend-requests/${requestId.value}/accept",
        body = "{}",
    ) {
        store.removeRequest(requestId.value)
        refreshActiveSocial()
    }

    override suspend fun declineRequest(requestId: FriendRequestId): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/friend-requests/${requestId.value}/decline",
        body = "{}",
    ) { store.removeRequest(requestId.value) }

    override suspend fun cancelRequest(requestId: FriendRequestId): SocialResult<Unit> = mutation(
        method = "DELETE",
        path = "/v2/friend-requests/${requestId.value}",
    ) { store.removeRequest(requestId.value) }

    private fun record(profile: PublicProfileDto) = characters.record(profile.userId, profile.character)

    override suspend fun searchExactUsername(username: Username): SocialResult<PublicUserProfile?> {
        if (!enabled) return disabled()
        return decode(
            client.get("/v2/users/search?username=${username.value.urlEncode()}"),
        ) { body -> json.decodeFromString<SearchResponseDto>(body).result?.also(::record)?.toDomain() }
    }

    override suspend fun loadAvatar(userId: UserId): SocialResult<ByteArray?> {
        if (!enabled) return disabled()
        avatarCache[userId]?.let { return SocialResult.Success(it) }
        if (userId in missingAvatars) return SocialResult.Success(null)
        return when (val result = client.getBinary("/v2/users/${userId.value.urlEncode()}/avatar")) {
            is WorkerBinaryResult.Success -> SocialResult.Success(result.response.body.also { avatarCache[userId] = it })
            is WorkerBinaryResult.Failure -> {
                val error = result.error
                if (error is WorkerNetworkError.HttpFailure && error.statusCode == 404) {
                    missingAvatars += userId
                    SocialResult.Success(null)
                } else {
                    SocialResult.Failure(error.toSocialFailure())
                }
            }
        }
    }

    override suspend fun createInvite(): SocialResult<FriendInvite> {
        if (!enabled) return disabled()
        return when (val result = client.sendJson(
                method = "POST",
                path = "/v2/friend-invites",
                body = "{}",
                headers = mutationHeaders(),
            )) {
            is WorkerApiResult.Success -> runCatching {
                json.decodeFromString<CreateInviteResponseDto>(result.response.body)
            }.fold(
                onSuccess = { dto ->
                    if (dto.tokenAlreadyReturned) {
                        SocialResult.Failure(SocialFailure.InviteLinkAlreadyCreated)
                    } else {
                        val token = InviteToken.parse(dto.token)
                        val invitationUrl = dto.invitationUrl
                        if (token == null || invitationUrl.isNullOrBlank()) {
                            SocialResult.Failure(SocialFailure.Unknown)
                        } else {
                            SocialResult.Success(
                                FriendInvite(
                                    token = token,
                                    inviteUrl = invitationUrl,
                                    expiresAtEpochMillis = dto.expiresAt.epochMillis(),
                                ),
                            )
                        }
                    }
                },
                onFailure = { SocialResult.Failure(SocialFailure.Unknown) },
            )
            is WorkerApiResult.Failure -> SocialResult.Failure(result.error.toSocialFailure())
        }
    }

    override suspend fun resolveInvite(token: InviteToken): SocialResult<ResolvedFriendInvite> {
        if (!enabled) return disabled()
        return decode(client.get("/v2/friend-invites/${token.value.urlEncode()}")) { body ->
            val dto = json.decodeFromString<ResolveInviteResponseDto>(body)
            record(dto.inviter)
            ResolvedFriendInvite(dto.inviter.toDomain(), dto.expiresAt.epochMillis())
        }
    }

    override suspend fun acceptInvite(token: InviteToken): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/friend-invites/${token.value.urlEncode()}/accept",
        body = "{}",
    ) { refreshActiveSocial() }

    override suspend fun declineInvite(token: InviteToken): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/friend-invites/${token.value.urlEncode()}/decline",
        body = "{}",
    )

    override fun observeBlockedUsers(ownerUserId: UserId): Flow<List<BlockedUser>> =
        store.observeBlockedUsers(ownerUserId)

    override suspend fun refreshBlockedUsers(ownerUserId: UserId): SocialResult<Boolean> = blockedSync.withLock {
        fetchBlockedUsers(ownerUserId, cursor = null, replace = true).hasMore()
    }

    override suspend fun loadNextBlockedUsers(ownerUserId: UserId): SocialResult<SocialPage<BlockedUser>> =
        blockedSync.withLock {
            val cursor = runCatching { store.nextCursor(ownerUserId, SocialCollection.BLOCKED_USERS) }
                .getOrElse { return@withLock SocialResult.Failure(SocialFailure.ActivationRequired) }
                ?: return@withLock SocialResult.Success(SocialPage(emptyList(), null))
            fetchBlockedUsers(ownerUserId, cursor, replace = false)
        }

    override suspend fun blockUser(userId: UserId): SocialResult<Unit> = mutation(
        method = "POST",
        path = "/v2/blocks",
        body = json.encodeToString(BlockUserDto(userId.value)),
    ) { refreshActiveSocial(includeBlocks = true) }

    override suspend fun unblockUser(userId: UserId): SocialResult<Unit> = mutation(
        method = "DELETE",
        path = "/v2/blocks/${userId.value}",
    ) { store.removeBlockedUser(userId) }

    private suspend fun fetchFriends(
        ownerUserId: UserId,
        cursor: String?,
        replace: Boolean,
    ): SocialResult<SocialPage<Friend>> {
        if (!enabled) return disabled()
        val path = pagedPath("/v2/friends", cursor)
        return decode(client.get(path)) { body ->
            val dto = json.decodeFromString<FriendsPageDto>(body)
            dto.items.forEach { characters.record(it.userId, it.character) }
            val page = SocialPage(dto.items.map(FriendDto::toDomain), dto.nextCursor)
            store.writeFriends(ownerUserId, page.cached(), replace)
            page
        }
    }

    private suspend fun fetchRequests(
        ownerUserId: UserId,
        direction: FriendRequestDirection,
        cursor: String?,
        replace: Boolean,
    ): SocialResult<SocialPage<FriendRequest>> {
        if (!enabled) return disabled()
        val directionValue = direction.name.lowercase()
        val path = pagedPath("/v2/friend-requests?direction=$directionValue", cursor, hasQuery = true)
        return decode(client.get(path)) { body ->
            val dto = json.decodeFromString<RequestsPageDto>(body)
            dto.items.forEach { record(it.profile) }
            val page = SocialPage(dto.items.map(FriendRequestDto::toDomain), dto.nextCursor)
            store.writeRequests(
                ownerUserId,
                direction,
                page.cached(exactCount = dto.pendingIncomingCount.takeIf {
                    direction == FriendRequestDirection.INCOMING
                }),
                replace,
            )
            page
        }
    }

    private suspend fun fetchBlockedUsers(
        ownerUserId: UserId,
        cursor: String?,
        replace: Boolean,
    ): SocialResult<SocialPage<BlockedUser>> {
        if (!enabled) return disabled()
        return decode(client.get(pagedPath("/v2/blocks", cursor))) { body ->
            val dto = json.decodeFromString<BlockedPageDto>(body)
            val page = SocialPage(dto.items.map(BlockedUserDto::toDomain), dto.nextCursor)
            store.writeBlockedUsers(ownerUserId, page.cached(), replace)
            page
        }
    }

    private suspend fun mutation(
        method: String,
        path: String,
        body: String? = null,
        onSuccess: suspend () -> Unit = {},
    ): SocialResult<Unit> {
        if (!enabled) return disabled()
        return when (val result = client.sendJson(method, path, body, mutationHeaders())) {
            is WorkerApiResult.Success -> runCatching { onSuccess() }
                .fold(
                    onSuccess = { SocialResult.Success(Unit) },
                    onFailure = { SocialResult.Failure(SocialFailure.Unknown) },
                )
            is WorkerApiResult.Failure -> SocialResult.Failure(result.error.toSocialFailure())
        }
    }

    private suspend fun refreshActiveRequests() {
        val owner = store.activeAccountId()?.let(::UserId) ?: return
        refreshRequests(owner)
    }

    private suspend fun refreshActiveSocial(includeBlocks: Boolean = false) {
        val owner = store.activeAccountId()?.let(::UserId) ?: return
        refreshFriends(owner)
        refreshRequests(owner)
        if (includeBlocks) refreshBlockedUsers(owner)
    }

    private suspend fun <T> decode(result: WorkerApiResult, mapper: suspend (String) -> T): SocialResult<T> =
        when (result) {
            is WorkerApiResult.Success -> runCatching { mapper(result.response.body) }
                .fold(
                    onSuccess = { SocialResult.Success(it) },
                    onFailure = { SocialResult.Failure(SocialFailure.Unknown) },
                )
            is WorkerApiResult.Failure -> SocialResult.Failure(result.error.toSocialFailure())
        }

    private fun mutationHeaders() = mapOf("Idempotency-Key" to idempotencyKey())

    private fun pagedPath(base: String, cursor: String?, hasQuery: Boolean = false): String = buildString {
        append(base)
        append(if (hasQuery) '&' else '?')
        append("limit=50")
        if (cursor != null) append("&cursor=${cursor.urlEncode()}")
    }

    private fun <T> disabled(): SocialResult<T> = SocialResult.Failure(SocialFailure.DependencyUnavailable)

    private fun <T> SocialResult<SocialPage<T>>.hasMore(): SocialResult<Boolean> = when (this) {
        is SocialResult.Success -> SocialResult.Success(value.nextCursor != null)
        is SocialResult.Failure -> this
    }

    private fun <T> SocialResult<T>.toUnit(): SocialResult<Unit> = when (this) {
        is SocialResult.Success -> SocialResult.Success(Unit)
        is SocialResult.Failure -> this
    }

    private fun <T> SocialPage<T>.cached(exactCount: Int? = null) = CachedPage(
        items = items,
        nextCursor = nextCursor,
        syncedAtEpochMillis = nowEpochMillis(),
        exactCount = exactCount,
    )
}

private fun WorkerNetworkError.toSocialFailure(): SocialFailure {
    if (this is WorkerNetworkError.ConnectionFailed || this is WorkerNetworkError.Timeout) {
        return SocialFailure.Offline
    }
    if (this !is WorkerNetworkError.HttpFailure) return SocialFailure.Unknown
    val code = Regex("\"code\"\\s*:\\s*\"([A-Z0-9_]+)\"").find(body)?.groupValues?.get(1)
    return when (code) {
        "AUTH_REQUIRED", "TOKEN_REVOKED" -> SocialFailure.AuthenticationRequired
        "ACCOUNT_ACTIVATION_REQUIRED" -> SocialFailure.ActivationRequired
        "INVALID_INPUT", "INVALID_CURSOR" -> SocialFailure.InvalidInput
        "RELATIONSHIP_NOT_FOUND", "NOT_FOUND" -> SocialFailure.NotFound
        "REQUEST_COOLDOWN_ACTIVE" -> SocialFailure.RequestCooldown
        "FRIEND_LIMIT_REACHED" -> SocialFailure.FriendLimitReached
        "INVITE_UNAVAILABLE" -> SocialFailure.InviteUnavailable
        "IDEMPOTENCY_KEY_REUSED", "IDEMPOTENCY_REQUEST_IN_PROGRESS", "IDEMPOTENCY_RETRY_REQUIRED" ->
            SocialFailure.Conflict
        "RATE_LIMITED" -> SocialFailure.RateLimited(retryAfterSeconds = null)
        "DATABASE_UNAVAILABLE", "FRIENDS_DISABLED", "ACCOUNT_FOUNDATION_DISABLED" ->
            SocialFailure.DependencyUnavailable
        else -> SocialFailure.Unknown
    }
}

private fun PublicProfileDto.toDomain() = PublicUserProfile(
    userId = UserId(userId),
    username = requireNotNull(Username.parse(username)),
    displayName = displayName,
    avatarUrl = avatar.url,
    relationshipState = relationshipState.toRelationshipState(),
    pendingRequestId = pendingRequestId?.let(::FriendRequestId),
)

private fun String.toRelationshipState(): RelationshipState = when (this) {
    "SELF" -> RelationshipState.SELF
    "FRIEND" -> RelationshipState.FRIEND
    "INCOMING_REQUEST" -> RelationshipState.INCOMING_PENDING
    "OUTGOING_REQUEST" -> RelationshipState.OUTGOING_PENDING
    "BLOCKED" -> RelationshipState.BLOCKED
    else -> RelationshipState.NONE
}

private fun FriendDto.toDomain() = Friend(
    profile = profile.toDomain(),
    friendshipCreatedAtEpochMillis = friendshipCreatedAt.epochMillis(),
    lastUsedAtEpochMillis = lastUsedAt?.epochMillis(),
)

private fun FriendRequestDto.toDomain() = FriendRequest(
    id = FriendRequestId(requestId),
    direction = FriendRequestDirection.valueOf(direction),
    profile = profile.toDomain(),
    createdAtEpochMillis = createdAt.epochMillis(),
    expiresAtEpochMillis = expiresAt.epochMillis(),
)

private fun BlockedUserDto.toDomain() = BlockedUser(
    profile = profile.toDomain().copy(relationshipState = RelationshipState.BLOCKED),
    blockedAtEpochMillis = blockedAt.epochMillis(),
)

private fun String.epochMillis(): Long = Instant.parse(this).toEpochMilli()
private fun String.urlEncode(): String = URLEncoder.encode(this, StandardCharsets.UTF_8.toString())

@Serializable
private data class AvatarDto(val available: Boolean, val url: String? = null)

@Serializable
private data class PublicProfileDto(
    val userId: String,
    val username: String,
    val displayName: String,
    val relationshipState: String,
    val avatar: AvatarDto,
    val pendingRequestId: String? = null,
    val character: String? = null,
)

@Serializable
private data class FriendDto(
    val userId: String,
    val username: String,
    val displayName: String,
    val relationshipState: String,
    val avatar: AvatarDto,
    val friendshipCreatedAt: String,
    val lastUsedAt: String? = null,
    val character: String? = null,
) {
    val profile: PublicProfileDto
        get() = PublicProfileDto(userId, username, displayName, relationshipState, avatar)
}

@Serializable
private data class FriendsPageDto(val items: List<FriendDto>, val nextCursor: String? = null)

@Serializable
private data class FriendRequestDto(
    val requestId: String,
    val direction: String,
    val profile: PublicProfileDto,
    val createdAt: String,
    val expiresAt: String,
)

@Serializable
private data class RequestsPageDto(
    val items: List<FriendRequestDto>,
    val nextCursor: String? = null,
    val pendingIncomingCount: Int,
)

@Serializable
private data class SearchResponseDto(val result: PublicProfileDto? = null)

@Serializable
private data class BlockedUserDto(val profile: PublicProfileDto, val blockedAt: String)

@Serializable
private data class BlockedPageDto(val items: List<BlockedUserDto>, val nextCursor: String? = null)

@Serializable
private data class CreateInviteResponseDto(
    val token: String? = null,
    val invitationUrl: String? = null,
    val expiresAt: String,
    val tokenAlreadyReturned: Boolean = false,
)

@Serializable
private data class ResolveInviteResponseDto(
    val inviter: PublicProfileDto,
    val expiresAt: String,
)

@Serializable
private data class SendRequestDto(val recipientUserId: String)

@Serializable
private data class BlockUserDto(val userId: String)
