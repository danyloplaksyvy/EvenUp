package com.dps.setry.data.activity.impl

import com.dps.setry.core.model.PickedCharacterDirectory
import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.activity.api.ActivityCacheLifecycle
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityFailure
import com.dps.setry.domain.activity.api.ActivityFeed
import com.dps.setry.domain.activity.api.ActivityResult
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

class WorkerActivityRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val store: RoomActivityStore,
    private val enabled: Boolean,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
    private val idempotencyKey: () -> String = { "android-${UUID.randomUUID()}" },
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val characters: PickedCharacterDirectory = PickedCharacterDirectory.None,
) : ActivityRepository, ActivityCacheLifecycle {
    private val syncMutex = Mutex()

    override fun observeFeed(ownerUserId: UserId): Flow<ActivityFeed> = store.observeFeed(ownerUserId)
    override fun observeUnreadCount(ownerUserId: UserId): Flow<Int> = store.observeUnread(ownerUserId)

    override suspend fun refresh(ownerUserId: UserId): ActivityResult<Unit> = syncMutex.withLock {
        fetch(ownerUserId, cursor = null, replace = true).also {
            if (it is ActivityResult.Success) retryPendingSeen(ownerUserId)
        }
    }

    override suspend fun loadNextPage(ownerUserId: UserId): ActivityResult<Unit> = syncMutex.withLock {
        val cursor = store.state(ownerUserId)?.nextCursor ?: return@withLock ActivityResult.Success(Unit)
        fetch(ownerUserId, cursor, replace = false)
    }

    override suspend fun markSeen(ownerUserId: UserId): ActivityResult<Unit> = syncMutex.withLock {
        val state = store.state(ownerUserId) ?: return@withLock ActivityResult.Success(Unit)
        val cursor = state.markSeenCursor ?: return@withLock ActivityResult.Success(Unit)
        store.writeState(state.copy(unreadCount = 0, pendingSeenCursor = cursor))
        sendSeen(ownerUserId, cursor)
    }

    override suspend fun replaceActiveAccount(accountId: String) = store.activate(accountId)
    override suspend fun lock() = store.lock()
    override suspend fun clearAccount(accountId: String) = store.clearAccount(accountId)

    private suspend fun fetch(owner: UserId, cursor: String?, replace: Boolean): ActivityResult<Unit> {
        if (!enabled) return ActivityResult.Failure(ActivityFailure.DependencyUnavailable)
        val path = buildString {
            append("/v2/activity?limit=50")
            if (cursor != null) append("&cursor=${cursor.urlEncode()}")
        }
        return when (val response = client.get(path)) {
            is WorkerApiResult.Failure -> ActivityResult.Failure(response.error.toFailure())
            is WorkerApiResult.Success -> runCatching {
                val page = json.decodeFromString<ActivityPageDto>(response.response.body)
                page.events.forEach { event -> event.actor?.let { characters.record(it.userId, it.character) } }
                val previous = store.state(owner)
                val state = ActivityFeedStateEntity(
                    ownerUserId = owner.value,
                    nextCursor = page.nextCursor,
                    unreadCount = page.unreadCount.coerceAtLeast(0),
                    markSeenCursor = page.markSeenCursor,
                    pendingSeenCursor = previous?.pendingSeenCursor,
                    lastSuccessfulSyncEpochMillis = nowEpochMillis(),
                )
                // Event types this version doesn't know are skipped instead of breaking the whole feed.
                val entities = page.events.filter { it.type in KNOWN_EVENT_TYPES }.map { it.toEntity(owner) }
                if (replace) store.replace(owner, entities, state) else store.append(entities, state)
            }.fold(
                onSuccess = { ActivityResult.Success(Unit) },
                onFailure = { ActivityResult.Failure(ActivityFailure.InvalidResponse) },
            )
        }
    }

    private suspend fun retryPendingSeen(owner: UserId) {
        val cursor = store.state(owner)?.pendingSeenCursor ?: return
        sendSeen(owner, cursor)
    }

    private suspend fun sendSeen(owner: UserId, cursor: String): ActivityResult<Unit> {
        val response = client.sendJson(
            method = "POST",
            path = "/v2/activity/seen",
            body = json.encodeToString(MarkSeenRequestDto(cursor)),
            headers = mapOf("Idempotency-Key" to idempotencyKey()),
        )
        return when (response) {
            is WorkerApiResult.Failure -> ActivityResult.Failure(response.error.toFailure())
            is WorkerApiResult.Success -> {
                store.state(owner)?.let { current ->
                    if (current.pendingSeenCursor == cursor) {
                        store.writeState(current.copy(pendingSeenCursor = null, unreadCount = 0))
                    }
                }
                ActivityResult.Success(Unit)
            }
        }
    }
}

private fun WorkerNetworkError.toFailure(): ActivityFailure = when (this) {
    WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> ActivityFailure.Offline
    is WorkerNetworkError.HttpFailure -> when {
        statusCode == 401 -> ActivityFailure.AuthenticationRequired
        body.contains("ACCOUNT_ACTIVATION_REQUIRED") -> ActivityFailure.ActivationRequired
        body.contains("ACTIVITY_DISABLED") -> ActivityFailure.DependencyUnavailable
        else -> ActivityFailure.Unknown
    }
    else -> ActivityFailure.Unknown
}

private fun String.urlEncode(): String = URLEncoder.encode(this, StandardCharsets.UTF_8.toString())

@Serializable
private data class ActivityPageDto(
    val events: List<ActivityEventDto>,
    val nextCursor: String? = null,
    val unreadCount: Int,
    val markSeenCursor: String? = null,
)

@Serializable
private data class ActivityEventDto(
    val id: String,
    val type: String,
    val actor: ActivityActorDto? = null,
    val target: ActivityTargetDto,
    val occurredAt: String,
    val expense: ActivityExpenseDto? = null,
    val payment: ActivityPaymentDto? = null,
    val group: ActivityGroupDto? = null,
) {
    fun toEntity(owner: UserId) = ActivityEventEntity(
        ownerUserId = owner.value,
        eventId = id,
        type = type,
        actorUserId = actor?.userId,
        actorDisplayName = actor?.displayName,
        actorAvatarAvailable = actor?.avatarAvailable == true,
        actorCharacter = actor?.character,
        targetKind = target.kind,
        targetId = target.id,
        occurredAtEpochMillis = Instant.parse(occurredAt).toEpochMilli(),
        expenseTitle = expense?.title,
        expenseAmountMinor = expense?.amountMinor,
        expenseCurrency = expense?.currency,
        expenseDate = expense?.date,
        paymentAmountMinor = payment?.amountMinor,
        paymentCurrency = payment?.currency,
        paymentMethod = payment?.method,
        paymentStatus = payment?.status,
        paymentYouPaid = payment?.direction?.let { it == "YOU_PAID" },
        paymentRecordedByYou = payment?.recordedByYou,
        groupName = group?.name ?: expense?.groupName ?: payment?.groupName,
        expensePaidByYou = expense?.paidBy?.isYou,
        expensePayerName = expense?.paidBy?.displayName,
        expenseRole = expense?.you?.kind,
        expenseRoleAmountMinor = expense?.you?.amountMinor,
    )
}

private val KNOWN_EVENT_TYPES = ActivityEventType.entries.map { it.name }.toSet()

@Serializable private data class ActivityPaymentDto(
    val amountMinor: Long,
    val currency: String,
    val method: String,
    val status: String,
    val direction: String,
    val recordedByYou: Boolean = false,
    val groupName: String? = null,
)

@Serializable private data class ActivityActorDto(
    val userId: String,
    val displayName: String,
    val avatarAvailable: Boolean = false,
    val character: String? = null,
)
@Serializable private data class ActivityTargetDto(val kind: String, val id: String? = null)
@Serializable private data class ActivityExpenseDto(
    val title: String,
    val amountMinor: Long,
    val currency: String,
    val date: String? = null,
    val groupName: String? = null,
    val paidBy: ActivityPaidByDto? = null,
    val you: ActivityYouDto? = null,
)
@Serializable private data class ActivityPaidByDto(val displayName: String? = null, val isYou: Boolean = false)
@Serializable private data class ActivityYouDto(val kind: String, val amountMinor: Long = 0)
@Serializable private data class ActivityGroupDto(val id: String, val name: String)
@Serializable private data class MarkSeenRequestDto(val cursor: String)
