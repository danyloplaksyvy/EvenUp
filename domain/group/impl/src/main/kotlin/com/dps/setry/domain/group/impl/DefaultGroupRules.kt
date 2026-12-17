package com.dps.setry.domain.group.impl

import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupNameError
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.group.api.MemberBalance
import javax.inject.Inject

class DefaultGroupRules @Inject constructor() : GroupRules {
    override fun validateName(name: String): Pair<String?, GroupNameError?> {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> null to GroupNameError.Blank
            trimmed.length > GroupRules.MAX_NAME_LENGTH -> null to GroupNameError.TooLong
            else -> trimmed to null
        }
    }

    override fun standing(balances: List<CurrencyAmount>, total: ConvertedTotal?): GroupStanding {
        val open = balances.filter { it.amountMinor != 0L }
        if (open.isEmpty()) return GroupStanding.AllSquare
        if (total == null) return GroupStanding.Unconverted(open)
        return when {
            total.amountMinor > 0 -> GroupStanding.GetBack(total)
            total.amountMinor < 0 -> GroupStanding.YouOwe(total.copy(amountMinor = -total.amountMinor))
            // Balances in several currencies can convert to exactly zero; show them as they are.
            else -> GroupStanding.Unconverted(open)
        }
    }

    override fun overallStanding(overview: GroupsOverview): GroupStanding {
        val overall = overview.overall
            ?: return GroupStanding.Unconverted(
                overview.groups.flatMap { it.balances }
                    .groupBy { it.currency }
                    .map { (currency, amounts) -> CurrencyAmount(currency, amounts.sumOf { it.amountMinor }) }
                    .filter { it.amountMinor != 0L }
                    .sortedBy { it.currency },
            ).takeIf { it.balances.isNotEmpty() } ?: GroupStanding.AllSquare
        val net = overall.owedToYouMinor - overall.youOweMinor
        val total = ConvertedTotal(overall.currency, kotlin.math.abs(net), overall.approximate)
        return when {
            net > 0 -> GroupStanding.GetBack(total)
            net < 0 -> GroupStanding.YouOwe(total)
            else -> GroupStanding.AllSquare
        }
    }

    override fun orderMemberBalances(balances: List<MemberBalance>): List<MemberBalance> {
        fun net(balance: MemberBalance): Long =
            balance.total?.amountMinor ?: balance.balances.sumOf { it.amountMinor }
        val (owesYou, youOwe) = balances.filter { net(it) != 0L }.partition { net(it) > 0 }
        return owesYou.sortedByDescending { net(it) } + youOwe.sortedBy { net(it) }
    }

    override fun canLeave(detail: GroupDetail): Boolean = detail.yourBalances.all { it.amountMinor == 0L } &&
        detail.withMembers.all { member -> member.balances.all { it.amountMinor == 0L } }

    override fun preselectGroup(lastUsed: GroupId?, groups: List<GroupSummary>): GroupSummary? =
        lastUsed?.let { id -> groups.firstOrNull { it.id == id } }
}
