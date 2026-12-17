package com.dps.setry.domain.group.api

import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount

enum class GroupNameError { Blank, TooLong }

/** Where you stand in a group or across all groups (Figma ui v2 › 15, 17). */
sealed interface GroupStanding {
    data class GetBack(val total: ConvertedTotal) : GroupStanding
    data class YouOwe(val total: ConvertedTotal) : GroupStanding
    data object AllSquare : GroupStanding
    /** Balances exist but a rate to total them is missing; show them per currency. */
    data class Unconverted(val balances: List<CurrencyAmount>) : GroupStanding
}

/** Pure rules for groups; the server enforces the same ones. */
interface GroupRules {
    /** The trimmed name when valid, else why not. */
    fun validateName(name: String): Pair<String?, GroupNameError?>

    fun standing(balances: List<CurrencyAmount>, total: ConvertedTotal?): GroupStanding

    /** Overall headline on Groups: net of what you get back and what you owe across groups. */
    fun overallStanding(overview: GroupsOverview): GroupStanding

    /** "Your balances": people who owe you first, largest first, then people you owe, largest first. */
    fun orderMemberBalances(balances: List<MemberBalance>): List<MemberBalance>

    /** You can leave only when nothing is owed either way. */
    fun canLeave(detail: GroupDetail): Boolean

    /** Default group for a new expense: the last used one when you are still in it, else none. */
    fun preselectGroup(lastUsed: GroupId?, groups: List<GroupSummary>): GroupSummary?

    companion object {
        const val MAX_NAME_LENGTH = 60
    }
}
