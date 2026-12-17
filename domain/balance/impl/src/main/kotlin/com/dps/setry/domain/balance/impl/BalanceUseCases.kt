package com.dps.setry.domain.balance.impl

import com.dps.setry.domain.balance.api.BalanceDirection
import com.dps.setry.domain.balance.api.BalanceFilter
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.LedgerSections
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.SettleAmountError
import com.dps.setry.domain.balance.api.SettleOption
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.balance.api.SplitLedgerUseCase
import java.util.Locale
import javax.inject.Inject

class DefaultFilterFriendBalancesUseCase @Inject constructor() : FilterFriendBalancesUseCase {
    override fun invoke(friends: List<FriendBalance>, filter: BalanceFilter, query: String): List<FriendBalance> {
        val needle = query.trim().lowercase(Locale.ROOT).removePrefix("@")
        return friends.filter { friend ->
            val matchesQuery = needle.isEmpty() ||
                friend.friend.displayName.lowercase(Locale.ROOT).contains(needle) ||
                friend.friend.username.lowercase(Locale.ROOT).contains(needle)
            val matchesFilter = when (filter) {
                BalanceFilter.All -> true
                BalanceFilter.OweYou -> direction(friend) == BalanceDirection.OwesYou
                BalanceFilter.YouOwe -> direction(friend) == BalanceDirection.YouOwe
                BalanceFilter.Settled -> direction(friend) == BalanceDirection.Settled
            }
            matchesQuery && matchesFilter
        }
    }

    override fun direction(friend: FriendBalance): BalanceDirection {
        val amounts = friend.balances.filter { it.amountMinor != 0L }
        return when {
            amounts.isEmpty() -> BalanceDirection.Settled
            amounts.all { it.amountMinor > 0 } -> BalanceDirection.OwesYou
            amounts.all { it.amountMinor < 0 } -> BalanceDirection.YouOwe
            // Different currencies point different ways: the converted total decides when known.
            (friend.total?.amountMinor ?: 0L) > 0 -> BalanceDirection.OwesYou
            (friend.total?.amountMinor ?: 0L) < 0 -> BalanceDirection.YouOwe
            else -> BalanceDirection.Mixed
        }
    }

    override fun settleUpNext(friends: List<FriendBalance>, limit: Int): List<FriendBalance> {
        val open = friends.filter { direction(it) != BalanceDirection.Settled }
        val (converted, unconverted) = open.partition { it.total != null }
        return (converted.sortedByDescending { kotlin.math.abs(it.total!!.amountMinor) } + unconverted)
            .take(limit.coerceAtLeast(0))
    }
}

class DefaultSplitLedgerUseCase @Inject constructor() : SplitLedgerUseCase {
    override fun invoke(entries: List<LedgerEntry>, balances: List<CurrencyAmount>): LedgerSections {
        val remaining = balances.associate { it.currency to it.amountMinor }.toMutableMap()
        if (remaining.values.all { it == 0L }) return LedgerSections(whatItsFor = emptyList(), earlier = entries)
        // Walk back from now; the first point where the balance was zero ends "What it's for".
        entries.forEachIndexed { index, entry ->
            val effect = entry.balanceEffectMinor()
            remaining[entry.currency] = (remaining[entry.currency] ?: 0L) - effect
            if (remaining.values.all { it == 0L }) {
                return LedgerSections(whatItsFor = entries.take(index + 1), earlier = entries.drop(index + 1))
            }
        }
        return LedgerSections(whatItsFor = entries, earlier = emptyList())
    }

    private fun LedgerEntry.balanceEffectMinor(): Long = when (this) {
        is LedgerEntry.Expense -> amountMinor
        is LedgerEntry.Payment -> balanceEffectMinor
    }
}

class DefaultSettleUpUseCase @Inject constructor() : SettleUpUseCase {
    override fun options(balances: List<CurrencyAmount>, preferredCurrency: String?): List<SettleOption> =
        balances
            .filter { it.amountMinor != 0L }
            .map { balance ->
                SettleOption(
                    currency = balance.currency,
                    // They owe you: you mark their payment as received. You owe: you pay them.
                    direction = if (balance.amountMinor > 0) PaymentDirection.TheyPaid else PaymentDirection.YouPaid,
                    maxMinor = kotlin.math.abs(balance.amountMinor),
                )
            }
            .sortedWith(
                compareByDescending<SettleOption> { it.currency == preferredCurrency }
                    .thenByDescending { it.maxMinor }
                    .thenBy { it.currency },
            )

    override fun validate(option: SettleOption, amountMinor: Long): SettleAmountError? = when {
        amountMinor <= 0 -> SettleAmountError.NotPositive
        amountMinor > option.maxMinor -> SettleAmountError.MoreThanOwed
        else -> null
    }
}
