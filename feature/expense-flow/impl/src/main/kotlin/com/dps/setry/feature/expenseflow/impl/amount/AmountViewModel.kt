package com.dps.setry.feature.expenseflow.impl.amount

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import java.time.LocalDate
import java.util.Currency
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AmountViewModel(
    draftRepository: ExpenseDraftRepository,
    validateReceipt: ValidateReceiptUseCase,
    private val preferencesRepository: AiExpensePreferencesRepository,
    localeCurrency: String,
    today: LocalDate,
) : ViewModel() {
    private val presenter = AmountPresenter(draftRepository, validateReceipt)
    private val mutableUiState = MutableStateFlow(AmountUiState(currencyCode = localeCurrency, today = today))
    val uiState: StateFlow<AmountUiState> = mutableUiState.asStateFlow()
    private val mutableEffects = MutableSharedFlow<AmountEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<AmountEffect> = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            val saved = preferencesRepository.getDefaultCurrency()?.takeIf(::isCurrency)
            if (saved != null) onEvent(AmountUiEvent.CurrencySelected(saved), persist = false)
        }
    }

    fun onEvent(event: AmountUiEvent) = onEvent(event, persist = true)

    private fun onEvent(event: AmountUiEvent, persist: Boolean) {
        when (event) {
            AmountUiEvent.ContinueClick -> continueToSplit()
            is AmountUiEvent.CurrencySelected -> {
                mutableUiState.update { presenter.reduce(it, event) }
                // The picked currency becomes the default for the next expense and for "Describe it".
                if (persist) viewModelScope.launch { preferencesRepository.setDefaultCurrency(event.code) }
            }
            else -> mutableUiState.update { presenter.reduce(it, event) }
        }
    }

    private fun continueToSplit() {
        val state = mutableUiState.value
        if (state.isSaving) return
        presenter.validate(state)?.let { invalid ->
            mutableUiState.value = invalid
            return
        }
        mutableUiState.value = state.copy(isSaving = true, saveFailed = false)
        viewModelScope.launch {
            val saved = runCatching { presenter.saveDraft(state) }.getOrDefault(false)
            mutableUiState.update { it.copy(isSaving = false, saveFailed = !saved) }
            if (saved) mutableEffects.emit(AmountEffect.OpenSplit)
        }
    }

    companion object {
        fun factory(
            draftRepository: ExpenseDraftRepository,
            validateReceipt: ValidateReceiptUseCase,
            preferencesRepository: AiExpensePreferencesRepository,
            localeCurrency: String,
            today: LocalDate = LocalDate.now(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AmountViewModel(
                draftRepository,
                validateReceipt,
                preferencesRepository,
                localeCurrency,
                today,
            ) as T
        }
    }
}

private fun isCurrency(code: String): Boolean = runCatching { Currency.getInstance(code) }.isSuccess

/** Codes offered on the currency sheet: the current one first, then common ones. */
internal fun amountCurrencyOptions(current: String): List<String> =
    (listOf(current) + COMMON_CURRENCIES).distinct()

private val COMMON_CURRENCIES = listOf(
    "USD", "EUR", "GBP", "UAH", "PLN", "CZK", "CHF", "SEK", "NOK", "DKK", "CAD", "AUD", "JPY", "INR", "TRY",
)
