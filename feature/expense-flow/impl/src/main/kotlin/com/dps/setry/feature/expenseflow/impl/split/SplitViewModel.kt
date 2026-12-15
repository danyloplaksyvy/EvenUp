package com.dps.setry.feature.expenseflow.impl.split

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.data.expense.api.ExpenseDataException
import com.dps.setry.data.expense.api.ExpenseDataFailureReason
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiEvent
import com.dps.setry.feature.expenseflow.impl.reviewexpense.ReviewExpensePresenter
import com.dps.setry.feature.expenseflow.impl.reviewexpense.SaveReviewExpenseResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SplitEffect {
    data class Saved(val shareUrl: String, val guestPasscode: String) : SplitEffect
}

class SplitViewModel internal constructor(
    private val presenter: SplitPresenter,
    private val savePresenter: ReviewExpensePresenter,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(SplitUiState())
    val uiState: StateFlow<SplitUiState> = mutableUiState.asStateFlow()
    private val mutableEffects = MutableSharedFlow<SplitEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<SplitEffect> = mutableEffects.asSharedFlow()

    /** Events change state one at a time, so a fast typist never loses a key. */
    private val reduceLock = Mutex()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            mutableUiState.value = runCatching { presenter.load() }
                .getOrElse { SplitUiState(isLoading = false, missingDraft = true) }
        }
    }

    fun onEvent(event: SplitUiEvent) {
        when (event) {
            SplitUiEvent.SaveClick -> save()
            SplitUiEvent.GuestConversionConfirmed -> {
                val ids = mutableUiState.value.pendingGuestConversions.mapTo(mutableSetOf()) { ParticipantId(it.participantId) }
                mutableUiState.value = mutableUiState.value.copy(pendingGuestConversions = emptyList())
                if (ids.isNotEmpty()) save(convert = ids)
            }
            SplitUiEvent.GuestConversionDismissed -> mutableUiState.value =
                mutableUiState.value.copy(pendingGuestConversions = emptyList())
            SplitUiEvent.BackClick -> Unit
            else -> viewModelScope.launch {
                reduceLock.withLock {
                    mutableUiState.value = presenter.reduce(mutableUiState.value, event)
                }
                if (event is SplitUiEvent.People && event.event is ChoosePeopleUiEvent.ParticipantNameInputChanged) {
                    searchRemote(event.event.value)
                }
            }
        }
    }

    private fun searchRemote(query: String) {
        searchJob?.cancel()
        // Same rule as the people step: only text that can be a username is searched on Setry.
        if (Username.parse(query) == null) return
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MILLIS)
            val searched = runCatching { presenter.searchRemote(mutableUiState.value, query) }.getOrNull() ?: return@launch
            reduceLock.withLock {
                if (mutableUiState.value.people.participantNameInput == query) mutableUiState.value = searched
            }
        }
    }

    private fun save(convert: Set<ParticipantId> = emptySet()) {
        val state = mutableUiState.value
        if (state.isSaving) return
        presenter.saveBlocker(state)?.let { blocker ->
            mutableUiState.value = state.copy(saveBlocker = blocker)
            return
        }
        mutableUiState.value = state.copy(isSaving = true, saveError = null)
        viewModelScope.launch {
            val next = try {
                val result = if (convert.isEmpty()) {
                    if (!presenter.writeDraft(state)) SaveReviewExpenseResult.MissingDraft else savePresenter.saveDraft()
                } else {
                    savePresenter.convertLinkedParticipantsToGuestsAndSave(convert)
                }
                when (result) {
                    is SaveReviewExpenseResult.Saved -> {
                        mutableEffects.emit(SplitEffect.Saved(result.shareUrl, result.guestPasscode))
                        mutableUiState.value.copy(isSaving = false)
                    }
                    SaveReviewExpenseResult.MissingDraft -> mutableUiState.value.copy(isSaving = false, missingDraft = true)
                    is SaveReviewExpenseResult.Invalid -> mutableUiState.value.copy(isSaving = false, saveBlocker = SaveBlocker.Invalid)
                    is SaveReviewExpenseResult.LinkedParticipantsRequireGuestConversion -> mutableUiState.value.copy(
                        isSaving = false,
                        pendingGuestConversions = result.participants.map { GuestConversion(it.id.value, it.displayNameSnapshot) },
                    )
                }
            } catch (error: ExpenseDataException) {
                mutableUiState.value.copy(isSaving = false, saveError = error.reason.name)
            } catch (_: RuntimeException) {
                mutableUiState.value.copy(isSaving = false, saveError = ExpenseDataFailureReason.Unknown.name)
            }
            mutableUiState.value = next
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MILLIS = 400L

        internal fun factory(
            presenter: SplitPresenter,
            savePresenter: ReviewExpensePresenter,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SplitViewModel(presenter, savePresenter) as T
        }
    }
}
