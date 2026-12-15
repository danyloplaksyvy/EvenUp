package com.dps.setry.feature.expenseflow.impl.split

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.CalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeoplePresenter
import com.dps.setry.feature.expenseflow.impl.reviewexpense.ReviewExpensePresenter

/** Everything the Split screen reads and saves through. */
class SplitDependencies(
    val draftRepository: ExpenseDraftRepository,
    val expenseRepository: ExpenseRepository,
    val savedParticipantRepository: SavedParticipantRepository,
    val aiSessionRepository: AiExpenseSessionRepository,
    val accountRepository: AccountRepository,
    val buildSplit: BuildExpenseSplitUseCase,
    val calculateSummary: CalculateExpenseSummaryUseCase,
    val validateExpenseBeforeSave: ValidateExpenseBeforeSaveUseCase,
    val validateParticipants: ValidateParticipantsUseCase,
    val generateGuestPasscode: GenerateGuestPasscodeUseCase,
    val observeFriends: ObserveFriendsUseCase,
    val searchUserByUsername: SearchUserByUsernameUseCase,
    val selectFriendForExpense: SelectFriendForExpenseUseCase,
    val sendFriendRequest: SendFriendRequestUseCase,
    val socialAnalytics: SocialAnalytics,
    val convertLinkedParticipantsToGuests: ConvertLinkedParticipantsToGuestsUseCase,
    val pendingExpenseFriend: PendingExpenseFriendSelection,
)

@Composable
fun SplitRoute(
    dependencies: SplitDependencies,
    onBack: () -> Unit,
    onSaved: (shareUrl: String, guestPasscode: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = remember(dependencies) {
        with(dependencies) {
            SplitViewModel.factory(
                presenter = SplitPresenter(
                    draftRepository = draftRepository,
                    peoplePresenter = ChoosePeoplePresenter(
                        draftRepository = draftRepository,
                        savedParticipantRepository = savedParticipantRepository,
                        validateParticipants = validateParticipants,
                        accountRepository = accountRepository,
                        observeFriends = observeFriends,
                        searchUserByUsername = searchUserByUsername,
                        selectFriendForExpense = selectFriendForExpense,
                        sendFriendRequest = sendFriendRequest,
                        analytics = socialAnalytics,
                        pendingExpenseFriend = pendingExpenseFriend,
                    ),
                    buildSplit = buildSplit,
                    savedParticipantRepository = savedParticipantRepository,
                ),
                savePresenter = ReviewExpensePresenter(
                    draftRepository = draftRepository,
                    expenseRepository = expenseRepository,
                    calculateSummary = calculateSummary,
                    validateExpenseBeforeSave = validateExpenseBeforeSave,
                    generateGuestPasscode = generateGuestPasscode,
                    aiSessionRepository = aiSessionRepository,
                    accountRepository = accountRepository,
                    observeFriends = observeFriends,
                    convertLinkedParticipantsToGuests = convertLinkedParticipantsToGuests,
                ),
            )
        }
    }
    val viewModel: SplitViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val currentOnSaved by rememberUpdatedState(onSaved)

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SplitEffect.Saved -> {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnSaved(effect.shareUrl, effect.guestPasscode)
                }
            }
        }
    }

    SplitScreen(
        uiState = uiState,
        onEvent = { event ->
            if (event == SplitUiEvent.BackClick) onBack() else viewModel.onEvent(event)
        },
        modifier = modifier,
    )
}
