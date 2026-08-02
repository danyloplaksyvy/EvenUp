package com.dps.setry.feature.expenseflow.impl.reviewexpense

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseDataException
import com.dps.setry.data.expense.api.ExpenseDataFailureReason
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.domain.expense.api.CalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import kotlinx.coroutines.launch

@Composable
fun ReviewExpenseRoute(
    draftRepository: ExpenseDraftRepository,
    expenseRepository: ExpenseRepository,
    calculateSummary: CalculateExpenseSummaryUseCase,
    validateExpenseBeforeSave: ValidateExpenseBeforeSaveUseCase,
    generateGuestPasscode: GenerateGuestPasscodeUseCase,
    aiSessionRepository: AiExpenseSessionRepository? = null,
    accountRepository: AccountRepository,
    observeFriends: ObserveFriendsUseCase,
    convertLinkedParticipantsToGuests: ConvertLinkedParticipantsToGuestsUseCase,
    onBack: () -> Boolean,
    onSaved: (shareUrl: String, guestPasscode: String) -> Unit,
    authorizeSave: suspend () -> Boolean,
    onEditDescription: () -> Unit = {},
    onEditDetails: () -> Unit = {},
    onEditPeople: () -> Unit = {},
    onEditAssignments: () -> Unit = {},
    onEditFees: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val presenter = remember(
        draftRepository,
        expenseRepository,
        calculateSummary,
        validateExpenseBeforeSave,
        generateGuestPasscode,
        aiSessionRepository,
        accountRepository,
        observeFriends,
        convertLinkedParticipantsToGuests,
    ) {
        ReviewExpensePresenter(
            draftRepository = draftRepository,
            expenseRepository = expenseRepository,
            calculateSummary = calculateSummary,
            validateExpenseBeforeSave = validateExpenseBeforeSave,
            generateGuestPasscode = generateGuestPasscode,
            aiSessionRepository = aiSessionRepository,
            accountRepository = accountRepository,
            observeFriends = observeFriends,
            convertLinkedParticipantsToGuests = convertLinkedParticipantsToGuests,
        )
    }
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    var uiState by remember { mutableStateOf(ReviewExpenseUiState()) }

    fun saveExpense(convertParticipantIds: Set<ParticipantId> = emptySet()) {
        coroutineScope.launch {
            uiState = uiState.copy(isSaving = true, submitError = null, pendingGuestConversions = emptyList())
            uiState = try {
                val result = if (convertParticipantIds.isEmpty()) {
                    presenter.saveDraft()
                } else {
                    presenter.convertLinkedParticipantsToGuestsAndSave(convertParticipantIds)
                }
                when (result) {
                    is SaveReviewExpenseResult.Saved -> {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSaved(result.shareUrl, result.guestPasscode)
                        uiState.copy(isSaving = false)
                    }
                    SaveReviewExpenseResult.MissingDraft -> uiState.copy(
                        isSaving = false,
                        missingDraft = true,
                        submitError = "No expense draft was found.",
                    )
                    is SaveReviewExpenseResult.Invalid -> uiState.copy(
                        isSaving = false,
                        validationError = result.message,
                        canSave = false,
                    )
                    is SaveReviewExpenseResult.LinkedParticipantsRequireGuestConversion -> uiState.copy(
                        isSaving = false,
                        pendingGuestConversions = result.participants.map { participant ->
                            LinkedParticipantConversionUiState(
                                participantId = participant.id.value,
                                displayName = participant.displayNameSnapshot,
                            )
                        },
                    )
                }
            } catch (error: ExpenseDataException) {
                uiState.copy(
                    isSaving = false,
                    submitError = error.toUserMessage(),
                )
            } catch (_: RuntimeException) {
                uiState.copy(
                    isSaving = false,
                    submitError = "Could not save expense. Try again.",
                )
            }
        }
    }

    fun openStructuredEditor(action: () -> Unit) {
        coroutineScope.launch {
            presenter.markAiSessionManuallyEdited()
            action()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        coroutineScope.launch {
            uiState = try {
                presenter.load()
            } catch (_: RuntimeException) {
                ReviewExpenseUiState(
                    isLoading = false,
                    submitError = "Could not load expense review. Try again.",
                )
            }
        }
    }

    ReviewExpenseScreen(
        uiState = uiState,
        onEvent = { event ->
            when (event) {
                ReviewExpenseUiEvent.BackClick -> onBack()
                ReviewExpenseUiEvent.EditDescriptionClick -> onEditDescription()
                ReviewExpenseUiEvent.EditDetailsClick -> openStructuredEditor(onEditDetails)
                ReviewExpenseUiEvent.EditPeopleClick -> openStructuredEditor(onEditPeople)
                ReviewExpenseUiEvent.EditAssignmentsClick -> openStructuredEditor(onEditAssignments)
                ReviewExpenseUiEvent.EditFeesClick -> openStructuredEditor(onEditFees)
                ReviewExpenseUiEvent.SaveClick,
                ReviewExpenseUiEvent.SaveRetryClick,
                -> coroutineScope.launch {
                    if (authorizeSave()) saveExpense()
                }
                ReviewExpenseUiEvent.GuestConversionConfirmed -> {
                    val ids = uiState.pendingGuestConversions
                        .mapTo(mutableSetOf()) { ParticipantId(it.participantId) }
                    if (ids.isNotEmpty()) saveExpense(ids)
                }
                ReviewExpenseUiEvent.GuestConversionDismissed -> {
                    uiState = uiState.copy(pendingGuestConversions = emptyList())
                    onEditPeople()
                }
                else -> {
                    coroutineScope.launch {
                        uiState = try {
                            presenter.reduce(uiState, event)
                        } catch (_: RuntimeException) {
                            uiState.copy(submitError = "Could not update expense review. Try again.")
                        }
                    }
                }
            }
        },
        modifier = modifier,
    )
}

private fun ExpenseDataException.toUserMessage(): String = when (reason) {
    ExpenseDataFailureReason.Connection -> "No internet connection. Check your connection and try saving again."
    ExpenseDataFailureReason.Timeout -> "Saving took too long. Try again."
    ExpenseDataFailureReason.Rejected -> "The expense could not be saved. Review the details and try again."
    ExpenseDataFailureReason.Unknown -> "Could not save expense. Try again."
}
