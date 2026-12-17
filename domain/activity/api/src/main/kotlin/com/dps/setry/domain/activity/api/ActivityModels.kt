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
    PAYMENT_RECORDED,
    PAYMENT_CONFIRMED,
    PAYMENT_UNDONE,
    PAYMENT_NOT_RECEIVED,
    /** Someone added the viewer to a group (Redesign v2 Phase 4). */
    GROUP_MEMBER_ADDED,
}

data class ActivityActor(
    val userId: UserId,
    val displayName: String,
    val avatarAvailable: Boolean,
    /** The character the person picked (a design-system character name), or null if none. */
    val characterKey: String? = null,
)

sealed interface ActivityTarget {
    data class Expense(val expenseId: String) : ActivityTarget
    data class FriendRequest(val requestId: FriendRequestId) : ActivityTarget
    data class FriendProfile(val userId: UserId) : ActivityTarget
    /** A payment between the viewer and [friendUserId]; opens that friend's balance. */
    data class Payment(val paymentId: String, val friendUserId: UserId) : ActivityTarget
    /** A group the viewer is still a member of; opens the group. */
    data class Group(val groupId: String) : ActivityTarget
    data object Unavailable : ActivityTarget
}

/** Status of a payment as it is now, not as it was when the note was written. */
enum class ActivityPaymentStatus { RECORDED, CONFIRMED, UNDONE, NOT_RECEIVED }

data class ActivityPayment(
    val amountMinor: Long,
    val currency: String,
    val method: String,
    val status: ActivityPaymentStatus,
    /** True when the viewer paid the friend; false when the friend paid the viewer. */
    val youPaid: Boolean,
    val recordedByYou: Boolean,
) {
    /** The other person can confirm a payment that is still only recorded. */
    val canConfirm: Boolean get() = status == ActivityPaymentStatus.RECORDED && !recordedByYou

    /** Only the person who should have received the money can say it never arrived. */
    val canMarkNotReceived: Boolean get() = canConfirm && !youPaid
}

/** How an expense note concerns the viewer. */
enum class ActivityExpenseRole { LENT, BORROWED, NOT_INVOLVED }

data class ActivityExpenseInvolvement(
    val paidByYou: Boolean,
    val payerName: String?,
    val role: ActivityExpenseRole,
    /** What others owe you from it when [role] is LENT, your share when BORROWED. */
    val amountMinor: Long,
)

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
    val payment: ActivityPayment? = null,
    /** The group a note is about: the group you were added to, or the expense's or payment's. */
    val groupName: String? = null,
    val expenseInvolvement: ActivityExpenseInvolvement? = null,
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
