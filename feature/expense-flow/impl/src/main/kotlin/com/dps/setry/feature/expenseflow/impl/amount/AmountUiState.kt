package com.dps.setry.feature.expenseflow.impl.amount

import com.dps.setry.core.designsystem.api.SetryKey
import java.time.LocalDate

/**
 * The v2 Amount screen: a typed total, currency, name and date.
 * [amountText] holds what was typed, with "." as the decimal point ("84.5").
 */
data class AmountUiState(
    val currencyCode: String,
    val today: LocalDate,
    val date: LocalDate = today,
    val amountText: String = "",
    val name: String = "",
    val amountError: AmountError? = null,
    val nameError: NameError? = null,
    val currencySheetVisible: Boolean = false,
    val datePickerVisible: Boolean = false,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val fractionDigits: Int get() = AmountInput.fractionDigits(currencyCode)
    val amountMinor: Long get() = AmountInput.toMinor(amountText, fractionDigits)
    val hasAmount: Boolean get() = amountText.isNotEmpty()
}

enum class AmountError { Missing }

enum class NameError { Missing, TooLong }

sealed interface AmountUiEvent {
    data class Key(val key: SetryKey) : AmountUiEvent
    data class NameChanged(val value: String) : AmountUiEvent
    data object CurrencyClick : AmountUiEvent
    data class CurrencySelected(val code: String) : AmountUiEvent
    data object CurrencySheetDismissed : AmountUiEvent
    data object DateClick : AmountUiEvent
    data class DateSelected(val date: LocalDate) : AmountUiEvent
    data object DatePickerDismissed : AmountUiEvent
    data object ContinueClick : AmountUiEvent
    data object ScanReceiptClick : AmountUiEvent
    data object DescribeClick : AmountUiEvent
}

sealed interface AmountEffect {
    data object OpenSplit : AmountEffect
}
