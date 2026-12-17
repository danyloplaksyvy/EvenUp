package com.dps.setry.domain.group.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount

/**
 * Groups (Redesign v2 Phase 4). Amounts are integer minor units in their own currency. Sign: a
 * positive amount means others owe you; negative means you owe. Balances inside a group are per
 * pair and never simplified across people.
 */
@JvmInline
value class GroupId(val value: String) {
    init { require(value.isNotBlank()) }
}

/** "What is it for?" tiles on New group (Figma ui v2 › 16). */
enum class GroupKind { Trip, Flat, Dinner, Gift, Other }

data class GroupSummary(
    val id: GroupId,
    val name: String,
    val kind: GroupKind,
    val memberCount: Int,
    val updatedAtEpochMillis: Long,
    /** Your balance in the group per currency; empty means settled. */
    val balances: List<CurrencyAmount>,
    val total: ConvertedTotal?,
) {
    val settled: Boolean get() = balances.isEmpty()
}

data class GroupsOverall(
    val currency: String,
    val owedToYouMinor: Long,
    val youOweMinor: Long,
    val approximate: Boolean,
)

data class GroupsOverview(
    val displayCurrency: String,
    val groups: List<GroupSummary>,
    /** Null when an exchange rate needed for the total is missing. */
    val overall: GroupsOverall?,
)

data class GroupMember(
    val userId: UserId,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean,
    val isYou: Boolean,
    val isFriend: Boolean,
)

/** Your balance with one other member: positive means they owe you. */
data class MemberBalance(
    val userId: UserId,
    val displayName: String?,
    val balances: List<CurrencyAmount>,
    val total: ConvertedTotal?,
)

/** "Between others" (Figma ui v2 › 18): [debtorName] owes [creditorName]. */
data class OtherDebt(
    val debtorUserId: UserId,
    val debtorName: String?,
    val creditorUserId: UserId,
    val creditorName: String?,
    val currency: String,
    val amountMinor: Long,
)

/** Figma ui v2 › 17: "you lent", "you owe", "not involved". */
enum class Involvement { Lent, Borrowed, NotInvolved }

data class GroupExpense(
    val id: String,
    val title: String,
    val date: String?,
    val occurredAtEpochMillis: Long,
    val currency: String,
    val totalMinor: Long,
    val paidByUserId: UserId?,
    val paidByName: String?,
    val paidByYou: Boolean,
    val involvement: Involvement,
    /** What you lent or owe for this expense; zero when not involved. */
    val involvementMinor: Long,
)

data class GroupDetail(
    val id: GroupId,
    val name: String,
    val kind: GroupKind,
    val displayCurrency: String,
    val members: List<GroupMember>,
    /** Total spent per currency. */
    val spent: List<CurrencyAmount>,
    val yourBalances: List<CurrencyAmount>,
    val yourTotal: ConvertedTotal?,
    val withMembers: List<MemberBalance>,
    val betweenOthers: List<OtherDebt>,
    /** Newest first. */
    val expenses: List<GroupExpense>,
)

data class CreateGroupCommand(
    val name: String,
    val kind: GroupKind,
    val memberUserIds: List<UserId>,
)

sealed interface GroupFailure {
    data object Offline : GroupFailure
    data object AuthenticationRequired : GroupFailure
    data object NotFound : GroupFailure
    /** Someone can't be added: not your friend, blocked, or no longer active. */
    data object MemberNotEligible : GroupFailure
    data object GroupFull : GroupFailure
    /** You still owe or are owed money in the group. */
    data object BalanceNotSettled : GroupFailure
    data object Unavailable : GroupFailure
    data object Unknown : GroupFailure
}

sealed interface GroupResult<out T> {
    data class Success<T>(val value: T) : GroupResult<T>
    data class Failure(val reason: GroupFailure) : GroupResult<Nothing>
}
