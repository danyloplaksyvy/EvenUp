package com.dps.setry.feature.expenseflow.impl.amount

import com.dps.setry.core.designsystem.api.SetryKey
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.receipt.api.ExpensePricingMode
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptValidationError
import com.dps.setry.domain.receipt.api.ReceiptValidationResult
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountPresenterTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test
    fun `typing builds the amount in minor units`() {
        assertEquals("84.5", type("84.5"))
        assertEquals(8_450L, AmountInput.toMinor("84.5", 2))
        assertEquals(8_405L, AmountInput.toMinor("84.05", 2))
        assertEquals(8_400L, AmountInput.toMinor("84.", 2))
        assertEquals(0L, AmountInput.toMinor("", 2))
    }

    @Test
    fun `typing stops at the currency's decimal places`() {
        assertEquals("1.25", type("1.257"))
        assertEquals("125", type("1.25", fractionDigits = 0))
    }

    @Test
    fun `typing ignores a second decimal point and leading zeros`() {
        assertEquals("1.5", type("1..5"))
        assertEquals("7", type("007"))
        assertEquals("0.5", type(".5"))
    }

    @Test
    fun `typing caps the whole part`() {
        assertEquals("9999999", type("99999999"))
        assertEquals("9999999.99", type("99999999.99"))
    }

    @Test
    fun `backspace removes the last key and clears a lone zero`() {
        assertEquals("84", AmountInput.apply("84.", SetryKey.Backspace, 2))
        assertEquals("", AmountInput.apply("0.", SetryKey.Backspace, 2).let { AmountInput.apply(it, SetryKey.Backspace, 2) })
        assertEquals("", AmountInput.apply("", SetryKey.Backspace, 2))
    }

    @Test
    fun `display groups digits and shows the typed fraction`() {
        assertEquals("\$0", AmountInput.display("", "USD", Locale.US))
        assertEquals("\$1,234.5", AmountInput.display("1234.5", "USD", Locale.US))
        assertEquals("€1.234,50", AmountInput.display("1234.50", "EUR", Locale.GERMANY).replace(" ", ""))
    }

    @Test
    fun `changing currency drops decimal places it does not have`() {
        val presenter = presenter()
        val state = AmountUiState(currencyCode = "USD", today = today, amountText = "12.50")

        val yen = presenter.reduce(state, AmountUiEvent.CurrencySelected("JPY"))

        assertEquals("12", yen.amountText)
        assertEquals(12L, yen.amountMinor)
        assertFalse(yen.currencySheetVisible)
    }

    @Test
    fun `future dates fall back to today`() {
        val state = presenter().reduce(
            AmountUiState(currencyCode = "USD", today = today, datePickerVisible = true),
            AmountUiEvent.DateSelected(today.plusDays(2)),
        )

        assertEquals(today, state.date)
        assertFalse(state.datePickerVisible)
    }

    @Test
    fun `continue needs an amount and a name`() {
        val presenter = presenter()

        val empty = presenter.validate(AmountUiState(currencyCode = "USD", today = today))
        assertEquals(AmountError.Missing, empty?.amountError)
        assertEquals(NameError.Missing, empty?.nameError)

        val zero = presenter.validate(AmountUiState(currencyCode = "USD", today = today, amountText = "0.00", name = "Dinner"))
        assertEquals(AmountError.Missing, zero?.amountError)
        assertNull(zero?.nameError)

        assertNull(presenter.validate(AmountUiState(currencyCode = "USD", today = today, amountText = "84", name = "Dinner")))
    }

    @Test
    fun `typing clears the amount error`() {
        val state = presenter().reduce(
            AmountUiState(currencyCode = "USD", today = today, amountError = AmountError.Missing),
            AmountUiEvent.Key(SetryKey.Digit(4)),
        )

        assertNull(state.amountError)
    }

    @Test
    fun `names over the limit are refused`() {
        val state = presenter().reduce(
            AmountUiState(currencyCode = "USD", today = today, name = "Dinner"),
            AmountUiEvent.NameChanged("x".repeat(AmountPresenter.MAX_NAME_LENGTH + 1)),
        )

        assertEquals("Dinner", state.name)
        assertEquals(NameError.TooLong, state.nameError)
    }

    @Test
    fun `save stores the total as one priced line named after the expense`() = runBlocking {
        val repository = FakeExpenseDraftRepository()
        val state = AmountUiState(
            currencyCode = "EUR",
            today = today,
            date = today.minusDays(1),
            amountText = "84",
            name = "  Dinner at Bistro Paul ",
        )

        assertTrue(presenter(repository).saveDraft(state))

        val receipt = requireNotNull(repository.draft).receipt
        assertEquals("Dinner at Bistro Paul", receipt.merchantName)
        assertEquals("EUR", receipt.currencyCode.value)
        assertEquals("2026-12-14", receipt.transactionDateLabel)
        assertEquals(ExpensePricingMode.Itemized, receipt.pricingMode)
        assertEquals(MoneyMinor(8_400), receipt.total)
        assertTrue(receipt.fees.isEmpty())
        val item = receipt.items.single()
        assertEquals("Dinner at Bistro Paul", item.name)
        assertEquals(1, item.quantity.value)
        assertEquals(MoneyMinor(8_400), item.totalPrice)
        assertTrue(requireNotNull(repository.draft).participants.isEmpty())
    }

    @Test
    fun `save keeps the old draft when the receipt is invalid`() = runBlocking {
        val repository = FakeExpenseDraftRepository()
        val presenter = AmountPresenter(
            repository,
            object : ValidateReceiptUseCase {
                override fun validate(receipt: Receipt) = ReceiptValidationResult(setOf(ReceiptValidationError.NoItems))
            },
        )

        assertFalse(presenter.saveDraft(AmountUiState(currencyCode = "USD", today = today, amountText = "5", name = "Taxi")))
        assertNull(repository.draft)
    }

    private fun type(keys: String, fractionDigits: Int = 2): String = keys.fold("") { text, char ->
        val key = if (char == '.') SetryKey.Decimal else SetryKey.Digit(char.digitToInt())
        AmountInput.apply(text, key, fractionDigits)
    }

    private fun presenter(repository: FakeExpenseDraftRepository = FakeExpenseDraftRepository()) =
        AmountPresenter(repository, AlwaysValidReceipt)

    private class FakeExpenseDraftRepository : ExpenseDraftRepository {
        var draft: ExpenseDraft? = null

        override suspend fun getDraft(): ExpenseDraft? = draft

        override suspend fun saveDraft(draft: ExpenseDraft) {
            this.draft = draft
        }

        override suspend fun clearDraft() {
            draft = null
        }
    }

    private object AlwaysValidReceipt : ValidateReceiptUseCase {
        override fun validate(receipt: Receipt): ReceiptValidationResult = ReceiptValidationResult.Valid
    }
}
