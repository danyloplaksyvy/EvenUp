package com.dps.setry.feature.expenseflow.impl.choosepeople

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
fun ChoosePeopleRoute(
    draftRepository: ExpenseDraftRepository,
    savedParticipantRepository: SavedParticipantRepository,
    validateParticipants: ValidateParticipantsUseCase,
    accountRepository: AccountRepository,
    observeFriends: ObserveFriendsUseCase,
    searchUserByUsername: SearchUserByUsernameUseCase,
    selectFriendForExpense: SelectFriendForExpenseUseCase,
    sendFriendRequest: SendFriendRequestUseCase,
    analytics: SocialAnalytics,
    pendingExpenseFriend: PendingExpenseFriendSelection,
    onBack: () -> Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val presenter = remember(
        draftRepository,
        savedParticipantRepository,
        validateParticipants,
        accountRepository,
        observeFriends,
        searchUserByUsername,
        selectFriendForExpense,
        sendFriendRequest,
        analytics,
        pendingExpenseFriend,
    ) {
        ChoosePeoplePresenter(
            draftRepository = draftRepository,
            savedParticipantRepository = savedParticipantRepository,
            validateParticipants = validateParticipants,
            accountRepository = accountRepository,
            observeFriends = observeFriends,
            searchUserByUsername = searchUserByUsername,
            selectFriendForExpense = selectFriendForExpense,
            sendFriendRequest = sendFriendRequest,
            analytics = analytics,
            pendingExpenseFriend = pendingExpenseFriend,
        )
    }
    val coroutineScope = rememberCoroutineScope()
    var uiState by remember { mutableStateOf(ChoosePeopleUiState()) }

    LaunchedEffect(presenter) {
        uiState = try {
            presenter.load()
        } catch (_: RuntimeException) {
            ChoosePeopleUiState(
                isLoading = false,
                submitError = "Could not load people. Try again.",
            )
        }
        presenter.observeSocialContext().collectLatest { context ->
            uiState = presenter.applySocialContext(uiState, context)
        }
    }

    LaunchedEffect(uiState.participantNameInput) {
        val query = uiState.participantNameInput
        if (Username.parse(query) == null) return@LaunchedEffect
        delay(500)
        if (uiState.participantNameInput != query) return@LaunchedEffect
        uiState = uiState.copy(isRemoteSearching = true, remoteSuggestion = null)
        val searched = presenter.searchRemote(uiState, query)
        if (uiState.participantNameInput == query) {
            uiState = uiState.copy(
                isRemoteSearching = searched.isRemoteSearching,
                remoteSuggestion = searched.remoteSuggestion,
                socialMessage = searched.socialMessage,
            )
        }
    }

    ChoosePeopleScreen(
        uiState = uiState,
        onEvent = { event ->
            when (event) {
                ChoosePeopleUiEvent.BackClick -> onBack()
                ChoosePeopleUiEvent.ContinueClick -> {
                    coroutineScope.launch {
                        uiState = uiState.copy(isSaving = true, fieldErrors = emptyMap(), submitError = null)
                        uiState = try {
                            when (val result = presenter.saveDraft(uiState)) {
                                SaveChoosePeopleResult.Saved -> {
                                    onContinue()
                                    uiState.copy(isSaving = false)
                                }
                                SaveChoosePeopleResult.MissingDraft -> {
                                    uiState.copy(
                                        isSaving = false,
                                        missingDraft = true,
                                        submitError = "No receipt draft was found.",
                                    )
                                }
                                is SaveChoosePeopleResult.Invalid -> {
                                    uiState.copy(isSaving = false, fieldErrors = result.fieldErrors)
                                }
                            }
                        } catch (_: RuntimeException) {
                            uiState.copy(
                                isSaving = false,
                                submitError = "Could not save people. Try again.",
                            )
                        }
                    }
                }
                else -> {
                    coroutineScope.launch {
                        uiState = try {
                            presenter.reduce(uiState, event)
                        } catch (_: RuntimeException) {
                            uiState.copy(submitError = "Could not update people. Try again.")
                        }
                    }
                }
            }
        },
        modifier = modifier,
    )
}
