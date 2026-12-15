package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.feature.expenseflow.impl.amount.AmountInput
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleParticipantUiState
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** "$21.00" for 2100 minor units of USD, in the locale's format. */
internal fun formatMinor(minor: Long, currencyCode: String, locale: Locale): String {
    val digits = AmountInput.fractionDigits(currencyCode)
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { currency = Currency.getInstance(currencyCode) }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return format.format(BigDecimal.valueOf(minor, digits))
}

/** "40" or "33.33" for basis points. */
internal fun formatBasisPoints(points: Int): String =
    BigDecimal.valueOf(points.toLong(), 2).stripTrailingZeros().toPlainString()

/** You are Clover, as in Figma; everyone else gets a stable character by their order. */
internal fun ChoosePeopleParticipantUiState.character(): SetryCharacter =
    if (source.isYou) SetryCharacter.Clover else OTHER_CHARACTERS[colorIndex.mod(OTHER_CHARACTERS.size)]

private val OTHER_CHARACTERS = SetryCharacter.entries - SetryCharacter.Clover
