package com.dps.setry.feature.subscription.impl

import com.dps.setry.core.billing.api.ProOffer
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * The yearly price per week, for "$0.58 a week" (Figma 26). Play gives prices in micros; this
 * divides with decimals and rounds half-even to the currency's minor unit. Display only.
 */
internal fun weeklyPrice(offer: ProOffer, locale: Locale = Locale.getDefault()): String? {
    val currency = runCatching { Currency.getInstance(offer.currencyCode) }.getOrNull() ?: return null
    val digits = currency.defaultFractionDigits.coerceAtLeast(0)
    val perWeek = BigDecimal.valueOf(offer.priceMicros)
        .divide(BigDecimal.valueOf(1_000_000L * WEEKS_PER_YEAR), digits, RoundingMode.HALF_EVEN)
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = currency
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return format.format(perWeek)
}

private const val WEEKS_PER_YEAR = 52L
