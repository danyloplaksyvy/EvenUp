package com.dps.setry.feature.expenseflow.impl.reviewexpense

sealed interface ReviewExpenseUiEvent {
    data object CalculationDetailsClick : ReviewExpenseUiEvent

    data object CalculationDetailsDismissed : ReviewExpenseUiEvent

    data object SaveClick : ReviewExpenseUiEvent

    data object SaveRetryClick : ReviewExpenseUiEvent

    data object GuestConversionConfirmed : ReviewExpenseUiEvent

    data object GuestConversionDismissed : ReviewExpenseUiEvent

    data object BackClick : ReviewExpenseUiEvent

    data object EditDescriptionClick : ReviewExpenseUiEvent
    data object EditDetailsClick : ReviewExpenseUiEvent
    data object EditPeopleClick : ReviewExpenseUiEvent
    data object EditAssignmentsClick : ReviewExpenseUiEvent
    data object EditFeesClick : ReviewExpenseUiEvent
}
