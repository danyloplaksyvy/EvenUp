package com.dps.setry.feature.expenseflow.impl.amount

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import java.util.Currency
import java.util.Locale

@Composable
fun AmountRoute(
    draftRepository: ExpenseDraftRepository,
    validateReceipt: ValidateReceiptUseCase,
    preferencesRepository: AiExpensePreferencesRepository,
    onScanReceipt: () -> Unit,
    onDescribe: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = Locale.getDefault()
    val factory = remember(draftRepository, validateReceipt, preferencesRepository, locale) {
        AmountViewModel.factory(
            draftRepository = draftRepository,
            validateReceipt = validateReceipt,
            preferencesRepository = preferencesRepository,
            localeCurrency = localeCurrency(locale),
        )
    }
    val viewModel: AmountViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnContinue by rememberUpdatedState(onContinue)

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                AmountEffect.OpenSplit -> currentOnContinue()
            }
        }
    }

    AmountScreen(
        uiState = uiState,
        onEvent = { event ->
            when (event) {
                AmountUiEvent.ScanReceiptClick -> onScanReceipt()
                AmountUiEvent.DescribeClick -> onDescribe()
                else -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
        locale = locale,
    )
}

private fun localeCurrency(locale: Locale): String =
    runCatching { Currency.getInstance(locale).currencyCode }
        .getOrNull()
        ?.takeUnless { it == "XXX" }
        ?: "USD"
