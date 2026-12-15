package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.model.UserId
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.participant.api.SavedParticipantName
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.ReceiptItemId
import com.dps.setry.feature.expenseflow.impl.amount.AmountInput
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeoplePresenter
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiEvent
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiState

/**
 * State changes for the Split screen. People come from [ChoosePeoplePresenter], so friend,
 * guest and saved-name rules stay in one place; the money comes from [BuildExpenseSplitUseCase].
 */
internal class SplitPresenter(
    private val draftRepository: ExpenseDraftRepository,
    private val peoplePresenter: ChoosePeoplePresenter,
    private val buildSplit: BuildExpenseSplitUseCase,
    private val savedParticipantRepository: SavedParticipantRepository,
) {
    suspend fun load(): SplitUiState {
        val draft = draftRepository.getDraft() ?: return SplitUiState(isLoading = false, missingDraft = true)
        val receipt = draft.receipt
        val lines = receipt.items.map { item ->
            SplitLine(item.id.value, item.name, item.quantity.value, item.totalPrice.value)
        }
        val assignees = draft.itemAssignments.associate { assignment ->
            assignment.receiptItemId.value to assignment.shares.mapTo(mutableSetOf()) { it.participantId.value }
        }
        val state = SplitUiState(
            isLoading = false,
            receipt = receipt,
            currencyCode = receipt.currencyCode.value,
            totalMinor = receipt.total.value,
            lines = lines,
            feeTotalMinor = receipt.fees.sumOf { it.amount.value },
            hasFees = receipt.fees.isNotEmpty(),
            people = peoplePresenter.load(),
            mode = if (lines.size > 1) SplitMode.Items else SplitMode.Equally,
            itemAssignees = if (lines.size > 1) assignees else emptyMap(),
        )
        return recompute(state)
    }

    suspend fun reduce(state: SplitUiState, event: SplitUiEvent): SplitUiState {
        val next = when (event) {
            is SplitUiEvent.ModeSelected -> state.copy(mode = event.mode)
            is SplitUiEvent.IncludedToggled -> state.copy(
                excluded = if (event.personId in state.excluded) state.excluded - event.personId else state.excluded + event.personId,
            )
            is SplitUiEvent.AmountChanged -> sanitizeAmount(event.value, state.fractionDigits)?.let { value ->
                state.copy(amountInputs = state.amountInputs + (event.personId to value))
            } ?: state
            is SplitUiEvent.PercentChanged -> sanitizePercent(event.value)?.let { value ->
                state.copy(percentInputs = state.percentInputs + (event.personId to value))
            } ?: state
            is SplitUiEvent.ItemAssigneeToggled -> {
                val current = state.itemAssignees[event.lineId].orEmpty()
                val updated = if (event.personId in current) current - event.personId else current + event.personId
                state.copy(itemAssignees = state.itemAssignees + (event.lineId to updated))
            }
            is SplitUiEvent.FeeModeSelected -> state.copy(feeMode = event.mode, sheet = null)
            is SplitUiEvent.OpenSheet -> state.copy(sheet = event.sheet)
            SplitUiEvent.SheetDismissed -> state.copy(
                sheet = null,
                people = state.people.copy(participantNameInput = "", fieldErrors = emptyMap()),
            )
            is SplitUiEvent.PayerSelected -> state.copy(people = state.people.copy(payerId = event.personId), sheet = null)
            is SplitUiEvent.People -> withPeople(state, peoplePresenter.reduce(state.people, event.event))
            SplitUiEvent.SaveClick,
            SplitUiEvent.GuestConversionConfirmed,
            SplitUiEvent.GuestConversionDismissed,
            SplitUiEvent.BackClick,
            -> state
        }
        return recompute(next.copy(saveBlocker = null, saveError = null))
    }

    suspend fun searchRemote(state: SplitUiState, query: String): SplitUiState =
        state.copy(people = peoplePresenter.searchRemote(state.people, query))

    /** People added through the sheet join the split; people who left drop their inputs. */
    private fun withPeople(state: SplitUiState, people: ChoosePeopleUiState): SplitUiState {
        val ids = people.participants.map { it.id }.toSet()
        return state.copy(
            people = people,
            excluded = state.excluded intersect ids,
            amountInputs = state.amountInputs.filterKeys { it in ids },
            percentInputs = state.percentInputs.filterKeys { it in ids },
            itemAssignees = state.itemAssignees.mapValues { (_, assigned) -> assigned intersect ids },
        )
    }

    fun recompute(state: SplitUiState): SplitUiState {
        val participants = participants(state.people)
        val payerId = payerId(state.people) ?: return state.copy(result = null)
        val method = when (state.mode) {
            SplitMode.Equally -> ExpenseSplitMethod.Equal(
                participants.filter { state.isIncluded(it.id.value) }.mapTo(mutableSetOf()) { it.id },
            )
            SplitMode.Amount -> ExpenseSplitMethod.Amounts(
                state.amountInputs.mapNotNull { (id, text) ->
                    text.takeIf { it.isNotEmpty() }?.let { ParticipantId(id) to MoneyMinor(AmountInput.toMinor(it, state.fractionDigits)) }
                }.toMap(),
            )
            SplitMode.Percent -> ExpenseSplitMethod.Percentages(
                state.percentInputs.mapNotNull { (id, text) ->
                    percentToBasisPoints(text)?.let { ParticipantId(id) to PercentageBasisPoints(it) }
                }.toMap(),
            )
            SplitMode.Items -> ExpenseSplitMethod.Items(
                state.itemAssignees.map { (lineId, people) -> ReceiptItemId(lineId) to people.mapTo(mutableSetOf(), ::ParticipantId) }.toMap(),
            )
        }
        val receipt = state.receipt ?: return state
        return state.copy(
            result = buildSplit.build(ExpenseSplitRequest(receipt, participants, payerId, method, state.feeMode)),
        )
    }

    /** Null when Save can go ahead. */
    fun saveBlocker(state: SplitUiState): SaveBlocker? {
        val result = state.result ?: return SaveBlocker.NeedsAnotherPerson
        val errors = result.errors
        return when {
            ExpenseSplitError.NobodyIncluded in errors -> SaveBlocker.NobodyIncluded
            ExpenseSplitError.AmountsDoNotMatchTotal in errors -> SaveBlocker.AmountsLeft
            ExpenseSplitError.PercentagesDoNotAddUp in errors -> SaveBlocker.PercentLeft
            ExpenseSplitError.UnassignedItems in errors -> SaveBlocker.ItemsLeft
            errors.isNotEmpty() -> SaveBlocker.Invalid
            keptParticipants(state).size < 2 -> SaveBlocker.NeedsAnotherPerson
            else -> null
        }
    }

    /** Writes the finished split into the draft so the shared save path can send it. */
    suspend fun writeDraft(state: SplitUiState): Boolean {
        val draft = draftRepository.getDraft() ?: return false
        val result = state.result ?: return false
        val kept = keptParticipants(state)
        draftRepository.saveDraft(
            draft.copy(
                participants = kept,
                payerId = payerId(state.people) ?: return false,
                itemAssignments = result.itemAssignments,
                feeAllocations = result.feeAllocations,
                baseAllocation = null,
            ),
        )
        kept.filter { it.source == ParticipantSource.MANUAL_GUEST || it.source == ParticipantSource.SAVED_LOCAL_NAME }
            .forEach { savedParticipantRepository.addSavedParticipantName(SavedParticipantName(it.name)) }
        return true
    }

    /** People with a share, plus the payer. People left out are not saved on the expense. */
    private fun keptParticipants(state: SplitUiState): List<Participant> {
        val payer = payerId(state.people)
        return participants(state.people).filter { it.id == payer || state.totalFor(it.id.value) != 0L }
    }

    private fun participants(people: ChoosePeopleUiState): List<Participant> =
        people.participants.mapIndexed { index, person ->
            Participant(
                id = ParticipantId(person.id),
                displayNameSnapshot = person.name.trim(),
                creationOrder = index,
                linkedUserId = person.linkedUserId?.let(::UserId),
                source = person.source,
            )
        }

    private fun payerId(people: ChoosePeopleUiState): ParticipantId? =
        people.payerId?.takeIf { id -> people.participants.any { it.id == id } }?.let(::ParticipantId)
            ?: people.participants.firstOrNull()?.id?.let(::ParticipantId)

    companion object {
        private const val MAX_WHOLE_DIGITS = 7

        fun sanitizeAmount(raw: String, fractionDigits: Int): String? {
            val text = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (text.count { it == '.' } > 1) return null
            if (fractionDigits == 0 && '.' in text) return null
            val whole = text.substringBefore('.')
            val fraction = text.substringAfter('.', "")
            if (whole.length > MAX_WHOLE_DIGITS || fraction.length > fractionDigits) return null
            return text
        }

        fun sanitizePercent(raw: String): String? {
            val text = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (text.count { it == '.' } > 1) return null
            if (text.substringAfter('.', "").length > 2) return null
            if (text.isNotEmpty() && (percentToBasisPoints(text) ?: return null) > PercentageBasisPoints.MAX_BASIS_POINTS) return null
            return text
        }

        /** "33.33" is 3333 basis points. */
        fun percentToBasisPoints(text: String): Int? {
            if (text.isEmpty() || text == ".") return null
            val whole = text.substringBefore('.').ifEmpty { "0" }.toIntOrNull() ?: return null
            val fraction = text.substringAfter('.', "").padEnd(2, '0').take(2).toIntOrNull() ?: return null
            return whole * 100 + fraction
        }
    }
}
