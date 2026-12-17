package com.dps.setry.feature.groups.impl

import com.dps.setry.core.designsystem.api.forUser
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dps.setry.core.designsystem.api.SetryCategory
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupKind
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

internal fun currencyDigits(currency: String): Int =
    runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.takeIf { it >= 0 } ?: 2

internal fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = currencyDigits(currency)
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { this.currency = Currency.getInstance(currency) }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return format.format(BigDecimal.valueOf(minor, digits))
}

/** "about $12.00" when the total was converted at today's rate. */
@Composable
internal fun ConvertedTotal.label(): String {
    val money = formatMoney(abs(amountMinor), currency)
    return if (approximate) stringResource(R.string.groups_approximate, money) else money
}

internal fun List<CurrencyAmount>.joined(): String =
    joinToString(" · ") { formatMoney(abs(it.amountMinor), it.currency) }

/** The member's character, stable by account (same as on Friends). */
@Composable
internal fun characterFor(userId: String): SetryCharacter = SetryCharacter.forUser(userId)

internal val GroupKind.category: SetryCategory
    get() = when (this) {
        GroupKind.Trip -> SetryCategory.Trip
        GroupKind.Flat -> SetryCategory.Home
        GroupKind.Dinner -> SetryCategory.Food
        GroupKind.Gift -> SetryCategory.Gift
        GroupKind.Other -> SetryCategory.Other
    }

internal val GroupKind.label: Int
    get() = when (this) {
        GroupKind.Trip -> R.string.groups_kind_trip
        GroupKind.Flat -> R.string.groups_kind_flat
        GroupKind.Dinner -> R.string.groups_kind_dinner
        GroupKind.Gift -> R.string.groups_kind_gift
        GroupKind.Other -> R.string.groups_kind_other
    }

/** "today", "yesterday", or "12 Dec". */
@Composable
internal fun relativeDay(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
    return when (ChronoUnit.DAYS.between(day, LocalDate.now(zone))) {
        0L -> stringResource(R.string.groups_today)
        1L -> stringResource(R.string.groups_yesterday)
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(day)
    }
}

@Composable
internal fun peopleCount(count: Int): String = pluralStringResource(R.plurals.groups_people, count, count)

internal val GroupFailure.message: Int
    get() = when (this) {
        GroupFailure.Offline -> R.string.groups_error_offline
        GroupFailure.MemberNotEligible -> R.string.groups_error_member
        GroupFailure.GroupFull -> R.string.groups_error_full
        GroupFailure.BalanceNotSettled -> R.string.groups_error_not_settled
        GroupFailure.NotFound -> R.string.groups_error_not_found
        GroupFailure.AuthenticationRequired -> R.string.groups_error_sign_in
        GroupFailure.Unavailable, GroupFailure.Unknown -> R.string.groups_error_generic
    }
