package com.dps.setry.feature.expenseflow.impl.amount

import com.dps.setry.core.designsystem.api.SetryKey
import java.text.DecimalFormatSymbols
import java.util.Currency
import java.util.Locale

/** Keypad typing and display for an amount. Text uses "." as the decimal point. */
internal object AmountInput {
    /** Up to 9 999 999 whole units; enough for one expense, and safe in minor units. */
    const val MAX_WHOLE_DIGITS = 7

    fun fractionDigits(currencyCode: String): Int =
        runCatching { Currency.getInstance(currencyCode).defaultFractionDigits }
            .getOrNull()
            ?.takeIf { it >= 0 }
            ?: 2

    fun apply(text: String, key: SetryKey, fractionDigits: Int): String {
        val whole = text.substringBefore('.')
        val hasPoint = '.' in text
        val fraction = if (hasPoint) text.substringAfter('.') else ""
        return when (key) {
            is SetryKey.Digit -> when {
                hasPoint -> if (fraction.length < fractionDigits) text + key.value else text
                text == "0" -> key.value.toString()
                whole.length >= MAX_WHOLE_DIGITS -> text
                else -> text + key.value
            }
            SetryKey.Decimal -> when {
                fractionDigits == 0 || hasPoint -> text
                text.isEmpty() -> "0."
                else -> "$text."
            }
            SetryKey.Backspace -> text.dropLast(1).let { if (it == "0") "" else it }
        }
    }

    /** Drops fraction digits the new currency does not have ("12.50" in JPY becomes "12"). */
    fun fitToCurrency(text: String, fractionDigits: Int): String {
        if ('.' !in text) return text
        if (fractionDigits == 0) return text.substringBefore('.')
        val fraction = text.substringAfter('.').take(fractionDigits)
        return text.substringBefore('.') + "." + fraction
    }

    fun toMinor(text: String, fractionDigits: Int): Long {
        if (text.isEmpty()) return 0
        val whole = text.substringBefore('.').ifEmpty { "0" }.toLong()
        val fraction = text.substringAfter('.', missingDelimiterValue = "").padEnd(fractionDigits, '0').take(fractionDigits)
        var scale = 1L
        repeat(fractionDigits) { scale *= 10 }
        return whole * scale + (fraction.ifEmpty { "0" }.toLong())
    }

    /**
     * "$84.5" while typing, "$0" when empty. Groups whole digits and uses the locale's
     * separators; the fraction shows exactly what was typed.
     */
    fun display(text: String, currencyCode: String, locale: Locale): String {
        val symbols = DecimalFormatSymbols.getInstance(locale)
        val whole = text.substringBefore('.').ifEmpty { "0" }
        val grouped = whole.reversed().chunked(3).joinToString(symbols.groupingSeparator.toString()).reversed()
        val fraction = if ('.' in text) symbols.decimalSeparator + text.substringAfter('.') else ""
        return symbol(currencyCode, locale) + grouped + fraction
    }

    fun decimalSymbol(locale: Locale): String = DecimalFormatSymbols.getInstance(locale).decimalSeparator.toString()

    fun symbol(currencyCode: String, locale: Locale): String =
        runCatching { Currency.getInstance(currencyCode).getSymbol(locale) }.getOrNull()
            ?.let { if (it == currencyCode) "$it " else it }
            ?: "$currencyCode "
}
