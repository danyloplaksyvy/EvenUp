package com.dps.setry.domain.balance.api

import com.dps.setry.core.model.UserId

/**
 * Balances between Setry friends (Redesign v2 Phase 3). Amounts are integer minor units in their
 * own currency. Sign: a positive amount means the friend owes you; negative means you owe them.
 */
data class CurrencyAmount(
    val currency: String,
    val amountMinor: Long,
)

/** One total in the user's default currency; [approximate] when other currencies were converted. */
data class ConvertedTotal(
    val currency: String,
    val amountMinor: Long,
    val approximate: Boolean,
)

data class BalanceFriend(
    val userId: UserId,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean,
)

data class FriendBalance(
    val friend: BalanceFriend,
    val lastExpenseTitle: String?,
    /** Non-zero balances only; empty means settled. */
    val balances: List<CurrencyAmount>,
    val total: ConvertedTotal?,
)

data class OverallBalance(
    val currency: String,
    val owedToYouMinor: Long,
    val youOweMinor: Long,
    val approximate: Boolean,
)

data class BalancesOverview(
    val displayCurrency: String,
    val rateDate: String?,
    val friends: List<FriendBalance>,
    /** Null when an exchange rate needed for the total is missing. */
    val overall: OverallBalance?,
)

enum class PaymentDirection { YouPaid, TheyPaid }

enum class PaymentMethod { Cash, BankTransfer }

enum class PaymentStatus { Recorded, Confirmed, Undone, NotReceived }

sealed interface LedgerEntry {
    val id: String
    val occurredAtEpochMillis: Long
    val currency: String

    /** A shared expense; [amountMinor] is what it adds to the balance (positive: they owe you). */
    data class Expense(
        override val id: String,
        override val occurredAtEpochMillis: Long,
        override val currency: String,
        val title: String,
        val date: String?,
        val amountMinor: Long,
    ) : LedgerEntry

    data class Payment(
        override val id: String,
        override val occurredAtEpochMillis: Long,
        override val currency: String,
        val direction: PaymentDirection,
        val recordedByYou: Boolean,
        val amountMinor: Long,
        val method: PaymentMethod,
        val status: PaymentStatus,
    ) : LedgerEntry {
        /** Undone and "Not received" payments no longer count. */
        val counts: Boolean get() = status == PaymentStatus.Recorded || status == PaymentStatus.Confirmed

        /** What it adds to the balance: paying them raises it, them paying you lowers it. */
        val balanceEffectMinor: Long
            get() = when {
                !counts -> 0
                direction == PaymentDirection.YouPaid -> amountMinor
                else -> -amountMinor
            }
    }
}

data class FriendLedger(
    val friend: BalanceFriend,
    val displayCurrency: String,
    val balances: List<CurrencyAmount>,
    val total: ConvertedTotal?,
    /** Newest first. */
    val entries: List<LedgerEntry>,
    /** When the next reminder may be sent to this friend; null when it may be sent now. */
    val nextReminderAtEpochMillis: Long? = null,
) {
    /** Reminders go only to a friend who owes the user something in some currency. */
    val friendOwesYou: Boolean get() = balances.any { it.amountMinor > 0 }
}

data class RecordPaymentCommand(
    val friendUserId: UserId,
    val direction: PaymentDirection,
    val amountMinor: Long,
    val currency: String,
    val method: PaymentMethod,
    val displayCurrency: String?,
    /** Set when settling inside a group; then the other person may be any member, friend or not. */
    val groupId: String? = null,
)

enum class PaymentAction { Undo, Confirm, NotReceived }

sealed interface BalanceFailure {
    data object Offline : BalanceFailure
    data object AuthenticationRequired : BalanceFailure
    data object NotFriends : BalanceFailure
    data object ExceedsBalance : BalanceFailure
    data object AlreadyResolved : BalanceFailure
    data object NotAllowed : BalanceFailure
    data object Unavailable : BalanceFailure
    /** There is nothing for the friend to settle (reminders). */
    data object NothingOwed : BalanceFailure
    /** Too many requests today (for example contact checks); try again later. */
    data object RateLimited : BalanceFailure
    data object Unknown : BalanceFailure
}

sealed interface BalanceResult<out T> {
    data class Success<T>(val value: T) : BalanceResult<T>
    data class Failure(val reason: BalanceFailure) : BalanceResult<Nothing>
}

/** A Setry account found from the user's contacts (opt-in on both sides). */
data class ContactMatch(
    val person: BalanceFriend,
    val isFriend: Boolean,
)
