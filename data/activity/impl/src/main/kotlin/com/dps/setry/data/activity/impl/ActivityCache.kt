package com.dps.setry.data.activity.impl

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.activity.api.ActivityActor
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventId
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityExpenseInvolvement
import com.dps.setry.domain.activity.api.ActivityExpenseRole
import com.dps.setry.domain.activity.api.ActivityFeed
import com.dps.setry.domain.activity.api.ActivityPayment
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.social.api.FriendRequestId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

@Entity(tableName = "activity_events", primaryKeys = ["ownerUserId", "eventId"])
internal data class ActivityEventEntity(
    val ownerUserId: String,
    val eventId: String,
    val type: String,
    val actorUserId: String?,
    val actorDisplayName: String?,
    val actorAvatarAvailable: Boolean,
    val actorCharacter: String? = null,
    val targetKind: String,
    val targetId: String?,
    val occurredAtEpochMillis: Long,
    val expenseTitle: String?,
    val expenseAmountMinor: Long?,
    val expenseCurrency: String?,
    val expenseDate: String?,
    val paymentAmountMinor: Long? = null,
    val paymentCurrency: String? = null,
    val paymentMethod: String? = null,
    val paymentStatus: String? = null,
    val paymentYouPaid: Boolean? = null,
    val paymentRecordedByYou: Boolean? = null,
    val groupName: String? = null,
    val expensePaidByYou: Boolean? = null,
    val expensePayerName: String? = null,
    val expenseRole: String? = null,
    val expenseRoleAmountMinor: Long? = null,
)

@Entity(tableName = "activity_feed_state")
internal data class ActivityFeedStateEntity(
    @PrimaryKey val ownerUserId: String,
    val nextCursor: String?,
    val unreadCount: Int,
    val markSeenCursor: String?,
    val pendingSeenCursor: String?,
    val lastSuccessfulSyncEpochMillis: Long?,
)

@Entity(tableName = "activity_cache_session")
internal data class ActivityCacheSessionEntity(
    @PrimaryKey val singletonId: Int = 1,
    val activeAccountId: String?,
    val lastAccountId: String?,
)

@Dao
internal interface ActivityDao {
    @Query("SELECT * FROM activity_events WHERE ownerUserId = :owner ORDER BY occurredAtEpochMillis DESC, eventId DESC")
    fun observeEvents(owner: String): Flow<List<ActivityEventEntity>>

    @Query("SELECT * FROM activity_feed_state WHERE ownerUserId = :owner")
    fun observeState(owner: String): Flow<ActivityFeedStateEntity?>

    @Query("SELECT * FROM activity_feed_state WHERE ownerUserId = :owner")
    suspend fun readState(owner: String): ActivityFeedStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvents(events: List<ActivityEventEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeState(state: ActivityFeedStateEntity)

    @Query("DELETE FROM activity_events WHERE ownerUserId = :owner")
    suspend fun deleteEvents(owner: String)

    @Query("DELETE FROM activity_feed_state WHERE ownerUserId = :owner")
    suspend fun deleteState(owner: String)

    @Query("SELECT * FROM activity_cache_session WHERE singletonId = 1")
    suspend fun readSession(): ActivityCacheSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun writeSession(session: ActivityCacheSessionEntity)

    @Transaction
    suspend fun replaceFirstPage(
        owner: String,
        events: List<ActivityEventEntity>,
        state: ActivityFeedStateEntity,
    ) {
        deleteEvents(owner)
        insertEvents(events)
        writeState(state)
    }

    @Transaction
    suspend fun appendPage(events: List<ActivityEventEntity>, state: ActivityFeedStateEntity) {
        insertEvents(events)
        writeState(state)
    }

    @Transaction
    suspend fun clearAccount(owner: String) {
        deleteEvents(owner)
        deleteState(owner)
    }

    @Transaction
    suspend fun activate(accountId: String) {
        val previous = readSession()?.lastAccountId
        if (previous != null && previous != accountId) clearAccount(previous)
        writeSession(ActivityCacheSessionEntity(activeAccountId = accountId, lastAccountId = accountId))
    }

    @Transaction
    suspend fun lockAndClear() {
        readSession()?.lastAccountId?.let { clearAccount(it) }
        writeSession(ActivityCacheSessionEntity(activeAccountId = null, lastAccountId = null))
    }
}

@Database(
    entities = [ActivityEventEntity::class, ActivityFeedStateEntity::class, ActivityCacheSessionEntity::class],
    version = 4,
    exportSchema = false,
)
internal abstract class ActivityDatabase : RoomDatabase() {
    abstract fun dao(): ActivityDao
}

class RoomActivityStore internal constructor(private val dao: ActivityDao) {
    fun observeFeed(owner: UserId): Flow<ActivityFeed> = combine(
        dao.observeEvents(owner.value),
        dao.observeState(owner.value),
    ) { events, state ->
        ActivityFeed(
            events = events.map(ActivityEventEntity::toDomain),
            unreadCount = state?.unreadCount ?: 0,
            nextCursor = state?.nextCursor,
            lastSuccessfulSyncEpochMillis = state?.lastSuccessfulSyncEpochMillis,
        )
    }

    fun observeUnread(owner: UserId): Flow<Int> = dao.observeState(owner.value).combine(
        dao.observeEvents(owner.value),
    ) { state, _ -> state?.unreadCount ?: 0 }

    internal suspend fun state(owner: UserId) = dao.readState(owner.value)
    internal suspend fun replace(owner: UserId, events: List<ActivityEventEntity>, state: ActivityFeedStateEntity) =
        dao.replaceFirstPage(owner.value, events, state)
    internal suspend fun append(events: List<ActivityEventEntity>, state: ActivityFeedStateEntity) =
        dao.appendPage(events, state)
    internal suspend fun writeState(state: ActivityFeedStateEntity) = dao.writeState(state)
    suspend fun activate(accountId: String) = dao.activate(accountId)
    suspend fun lock() = dao.lockAndClear()
    suspend fun clearAccount(accountId: String) = dao.clearAccount(accountId)

    companion object {
        fun create(context: Context): RoomActivityStore = RoomActivityStore(
            Room.databaseBuilder(
                context.applicationContext,
                ActivityDatabase::class.java,
                "setry_activity_cache.db",
            )
                // The feed is a cache of the server; a schema change simply refetches it.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build().dao(),
        )
    }
}

private fun ActivityEventEntity.toDomain(): ActivityEvent = ActivityEvent(
    id = ActivityEventId(eventId),
    type = ActivityEventType.valueOf(type),
    actor = actorUserId?.let { userId ->
        ActivityActor(UserId(userId), actorDisplayName.orEmpty(), actorAvatarAvailable, actorCharacter)
    },
    target = when (targetKind) {
        "EXPENSE" -> targetId?.let { ActivityTarget.Expense(it) } ?: ActivityTarget.Unavailable
        "FRIEND_REQUEST" -> targetId?.let { ActivityTarget.FriendRequest(FriendRequestId(it)) }
            ?: ActivityTarget.Unavailable
        "FRIEND_PROFILE" -> targetId?.let { ActivityTarget.FriendProfile(UserId(it)) }
            ?: ActivityTarget.Unavailable
        "PAYMENT" -> if (targetId != null && actorUserId != null) {
            ActivityTarget.Payment(targetId, UserId(actorUserId))
        } else {
            ActivityTarget.Unavailable
        }
        "GROUP" -> targetId?.let { ActivityTarget.Group(it) } ?: ActivityTarget.Unavailable
        else -> ActivityTarget.Unavailable
    },
    occurredAtEpochMillis = occurredAtEpochMillis,
    expenseTitle = expenseTitle,
    expenseAmountMinor = expenseAmountMinor,
    expenseCurrency = expenseCurrency,
    expenseDate = expenseDate,
    groupName = groupName,
    expenseInvolvement = expenseRole?.let { runCatching { ActivityExpenseRole.valueOf(it) }.getOrNull() }?.let { role ->
        ActivityExpenseInvolvement(
            paidByYou = expensePaidByYou == true,
            payerName = expensePayerName,
            role = role,
            amountMinor = expenseRoleAmountMinor ?: 0,
        )
    },
    payment = paymentAmountMinor?.let { amount ->
        val status = paymentStatus?.let { runCatching { ActivityPaymentStatus.valueOf(it) }.getOrNull() }
        if (paymentCurrency == null || status == null) {
            null
        } else {
            ActivityPayment(
                amountMinor = amount,
                currency = paymentCurrency,
                method = paymentMethod.orEmpty(),
                status = status,
                youPaid = paymentYouPaid == true,
                recordedByYou = paymentRecordedByYou == true,
            )
        }
    },
)
