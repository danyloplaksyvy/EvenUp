package com.dps.setry.feature.expenseflow.impl.amount

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.account.api.PendingActionState
import com.dps.setry.domain.account.api.PendingAuthAction
import com.dps.setry.domain.account.api.ProtectedActionDecision
import com.dps.setry.domain.account.api.ProtectedAuthActionType
import com.dps.setry.domain.account.api.RequireAuthenticationUseCase
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import com.dps.setry.feature.account.api.AuthenticationReason
import java.util.Currency
import java.util.Locale
import java.util.UUID
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupChip
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupSelection
import kotlinx.coroutines.launch

@Composable
fun AmountRoute(
    draftRepository: ExpenseDraftRepository,
    validateReceipt: ValidateReceiptUseCase,
    preferencesRepository: AiExpensePreferencesRepository,
    requireAuthentication: RequireAuthenticationUseCase,
    onAuthenticationRequired: (AuthenticationReason) -> Unit,
    onScanReceipt: () -> Unit,
    onDescribe: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    groupSelection: ExpenseGroupSelection? = null,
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
    val scope = rememberCoroutineScope()

    // Scanning reads the receipt on the server, so it needs sign-in; after sign-in the app
    // comes back here and opens the scanner (the pending action is resumed by the account flow).
    fun scanReceipt() {
        scope.launch {
            val pending = PendingAuthAction(
                id = UUID.randomUUID().toString(),
                type = ProtectedAuthActionType.OpenReceiptScan,
                reference = null,
                createdAtEpochMillis = System.currentTimeMillis(),
                state = PendingActionState.Pending,
            )
            when (requireAuthentication.require(pending)) {
                ProtectedActionDecision.Allowed -> onScanReceipt()
                is ProtectedActionDecision.AuthenticationRequired -> onAuthenticationRequired(AuthenticationReason.ReceiptScan)
            }
        }
    }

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
                AmountUiEvent.ScanReceiptClick -> scanReceipt()
                AmountUiEvent.DescribeClick -> onDescribe()
                else -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
        locale = locale,
        groupChip = {
            if (groupSelection != null) {
                val groupState by groupSelection.state.collectAsStateWithLifecycle()
                ExpenseGroupChip(
                    state = groupState,
                    onOpen = groupSelection::openPicker,
                    onSelect = groupSelection::select,
                    onDismiss = groupSelection::dismissPicker,
                )
            }
        },
    )
}

private fun localeCurrency(locale: Locale): String =
    runCatching { Currency.getInstance(locale).currencyCode }
        .getOrNull()
        ?.takeUnless { it == "XXX" }
        ?: "USD"
