package com.dps.setry.feature.expenseflow.impl.amount

import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import java.util.UUID

/**
 * State changes for the Amount screen, and the draft it hands to the next step.
 *
 * A typed total becomes one priced line named after the expense, with no fees, so the
 * existing item split modes and the `/v1/expenses` contract cover it.
 */
internal class AmountPresenter(
    private val draftRepository: ExpenseDraftRepository,
    private val validateReceipt: ValidateReceiptUseCase,
) {
    fun reduce(state: AmountUiState, event: AmountUiEvent): AmountUiState = when (event) {
        is AmountUiEvent.Key -> state.copy(
            amountText = AmountInput.apply(state.amountText, event.key, state.fractionDigits),
            amountError = null,
        )
        is AmountUiEvent.NameChanged -> if (event.value.length > MAX_NAME_LENGTH) {
            state.copy(nameError = NameError.TooLong)
        } else {
            state.copy(name = event.value, nameError = null)
        }
        AmountUiEvent.CurrencyClick -> state.copy(currencySheetVisible = true)
        is AmountUiEvent.CurrencySelected -> {
            val digits = AmountInput.fractionDigits(event.code)
            state.copy(
                currencyCode = event.code,
                amountText = AmountInput.fitToCurrency(state.amountText, digits),
                currencySheetVisible = false,
            )
        }
        AmountUiEvent.CurrencySheetDismissed -> state.copy(currencySheetVisible = false)
        AmountUiEvent.DateClick -> state.copy(datePickerVisible = true)
        is AmountUiEvent.DateSelected -> state.copy(
            date = if (event.date.isAfter(state.today)) state.today else event.date,
            datePickerVisible = false,
        )
        AmountUiEvent.DatePickerDismissed -> state.copy(datePickerVisible = false)
        AmountUiEvent.ContinueClick,
        AmountUiEvent.ScanReceiptClick,
        AmountUiEvent.DescribeClick,
        -> state
    }

    /** Shows what is missing; null when the screen can continue. */
    fun validate(state: AmountUiState): AmountUiState? {
        val amountError = AmountError.Missing.takeIf { state.amountMinor <= 0 }
        val nameError = NameError.Missing.takeIf { state.name.isBlank() }
        return if (amountError == null && nameError == null) {
            null
        } else {
            state.copy(amountError = amountError, nameError = nameError)
        }
    }

    suspend fun saveDraft(state: AmountUiState): Boolean {
        val name = state.name.trim()
        val total = MoneyMinor(state.amountMinor)
        val receipt = Receipt(
            merchantName = name,
            currencyCode = CurrencyCode(state.currencyCode),
            items = listOf(
                ReceiptItem(
                    id = ReceiptItemId(TOTAL_ITEM_ID),
                    name = name,
                    quantity = Quantity(1),
                    unitPrice = total,
                    totalPrice = total,
                ),
            ),
            fees = emptyList(),
            total = total,
            subtotal = total,
            transactionDateLabel = state.date.toString(),
        )
        if (!validateReceipt.validate(receipt).isValid) return false
        draftRepository.saveDraft(
            ExpenseDraft(
                id = ExpenseDraftId("draft-${UUID.randomUUID()}"),
                receipt = receipt,
                participants = emptyList(),
                payerId = ParticipantId(PENDING_PAYER_ID),
                itemAssignments = emptyList(),
                feeAllocations = emptyList(),
            ),
        )
        return true
    }

    companion object {
        const val MAX_NAME_LENGTH = 80
        const val TOTAL_ITEM_ID = "total"
        private const val PENDING_PAYER_ID = "pending-payer"
    }
}
