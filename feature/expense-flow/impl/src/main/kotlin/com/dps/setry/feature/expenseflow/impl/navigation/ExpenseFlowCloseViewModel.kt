package com.dps.setry.feature.expenseflow.impl.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.expenseinput.api.AiExpensePhase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

enum class ExpenseFlowCloseEffect { DISMISS }

/** Feature-owned guard for every exit from the transient expense-creation flow. */
@HiltViewModel
class ExpenseFlowCloseViewModel @Inject constructor(
    private val draft: ExpenseDraftRepository,
    private val aiSession: AiExpenseSessionRepository,
    private val pendingAuth: PendingAuthActionRepository,
    private val pendingFriend: PendingExpenseFriendSelection,
) : ViewModel() {
    private val confirmation = MutableStateFlow(false)
    val showConfirmation = confirmation.asStateFlow()

    private val effectsChannel = Channel<ExpenseFlowCloseEffect>(Channel.BUFFERED)
    val effects = effectsChannel.receiveAsFlow()

    fun requestClose() {
        viewModelScope.launch {
            val session = aiSession.getSession()
            val meaningful = draft.getDraft() != null || session?.let {
                it.description.isNotBlank() ||
                    it.interpretedDescription != null ||
                    it.extraction != null ||
                    it.clarificationHistory.isNotEmpty() ||
                    it.answerDraft.isNotBlank() ||
                    it.hasManualEdits ||
                    it.phase != AiExpensePhase.Idle
            } == true
            if (meaningful) confirmation.value = true
            else effectsChannel.send(ExpenseFlowCloseEffect.DISMISS)
        }
    }

    fun cancelClose() {
        confirmation.value = false
    }

    fun confirmClose() {
        viewModelScope.launch {
            draft.clearDraft()
            aiSession.clearSession()
            pendingAuth.clear()
            pendingFriend.clear()
            confirmation.value = false
            effectsChannel.send(ExpenseFlowCloseEffect.DISMISS)
        }
    }
}
