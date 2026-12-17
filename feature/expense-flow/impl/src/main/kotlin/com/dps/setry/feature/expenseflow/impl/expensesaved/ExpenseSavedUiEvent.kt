package com.dps.setry.feature.expenseflow.impl.expensesaved

sealed interface ExpenseSavedUiEvent {
    data object ShareInviteClick : ExpenseSavedUiEvent

    data object CopyLinkClick : ExpenseSavedUiEvent

    data object CopyCodeClick : ExpenseSavedUiEvent

    data object QrOpenClick : ExpenseSavedUiEvent

    data object AddAnotherClick : ExpenseSavedUiEvent

    data object BackToGroupClick : ExpenseSavedUiEvent
}
