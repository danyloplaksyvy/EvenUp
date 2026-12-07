package com.dps.setry.domain.activity.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.social.api.FriendRequestId

@JvmInline
value class ActivityEventId(val value: String) {
    init { require(value.isNotBlank()) }
}

enum class ActivityEventType {
    EXPENSE_CREATED,
    FRIEND_REQUEST_RECEIVED,
    FRIENDSHIP_CREATED,
}

data class ActivityActor(
    val userId: UserId,
    val displayName: String,
    val avatarAvailable: Boolean,
)

sealed interface ActivityTarget {
    data class Expense(val expenseId: String) : ActivityTarget
    data class FriendRequest(val requestId: FriendRequestId) : ActivityTarget
    data class FriendProfile(val userId: UserId) : ActivityTarget
    data object Unavailable : ActivityTarget
}

data class ActivityEvent(
    val id: ActivityEventId,
    val type: ActivityEventType,
    val actor: ActivityActor?,
    val target: ActivityTarget,
    val occurredAtEpochMillis: Long,
    val expenseTitle: String? = null,
    val expenseAmountMinor: Long? = null,
    val expenseCurrency: String? = null,
    val expenseDate: String? = null,
)

data class ActivityFeed(
    val events: List<ActivityEvent> = emptyList(),
    val unreadCount: Int = 0,
    val nextCursor: String? = null,
    val lastSuccessfulSyncEpochMillis: Long? = null,
)

sealed interface ActivityFailure {
    data object Offline : ActivityFailure
    data object AuthenticationRequired : ActivityFailure
    data object ActivationRequired : ActivityFailure
    data object DependencyUnavailable : ActivityFailure
    data object InvalidResponse : ActivityFailure
    data object Unknown : ActivityFailure
}

sealed interface ActivityResult<out T> {
    data class Success<T>(val value: T) : ActivityResult<T>
    data class Failure(val reason: ActivityFailure) : ActivityResult<Nothing>
}
