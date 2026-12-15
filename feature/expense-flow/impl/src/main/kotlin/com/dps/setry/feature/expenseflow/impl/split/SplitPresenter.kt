package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.model.UserId
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.ExpenseBaseAllocation
import com.dps.setry.domain.expense.api.ExpenseBaseAllocationMode
import com.dps.setry.domain.expense.api.ExpenseBaseParticipantShare
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.FeeAllocationMode
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemSplit
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.participant.api.SavedParticipantName
import com.dps.setry.domain.receipt.api.ExpensePricingMode
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptItem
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
        val totalOnly = draft.receipt.takeIf { it.pricingMode == ExpensePricingMode.TotalOnly }
        val receipt = totalOnly?.asPricedLine() ?: draft.receipt
        val digits = AmountInput.fractionDigits(receipt.currencyCode.value)
        val lines = receipt.items.map { item ->
            SplitLine(item.id.value, item.name, item.quantity.value, item.totalPrice.value)
        }
        val fees = receipt.fees.map { SplitFee(it.id.value, it.label, it.amount.value) }
        var state = SplitUiState(
            isLoading = false,
            receipt = receipt,
            totalOnlyReceipt = totalOnly,
            currencyCode = receipt.currencyCode.value,
            totalMinor = receipt.total.value,
            lines = lines,
            fees = fees,
            people = peoplePresenter.load(),
            mode = if (lines.size > 1) SplitMode.Items else SplitMode.Equally,
            lineInputs = draft.itemAssignments.associate { it.receiptItemId.value to it.toLineInput(digits) },
        )
        // A draft that already has a split (from Describe it, or a step back) opens as it was.
        val single = draft.itemAssignments.singleOrNull()?.takeIf { lines.size == 1 && fees.isEmpty() }
        if (single != null) {
            state = when (single.mode) {
                ItemAssignmentMode.CustomAmount -> state.copy(
                    mode = SplitMode.Amount,
                    amountInputs = single.shares.associate { it.participantId.value to minorToInput(it.amount.value, digits) },
                )
                ItemAssignmentMode.Percentage -> state.copy(
                    mode = SplitMode.Percent,
                    percentInputs = single.shares.associate { it.participantId.value to formatBasisPoints(it.percentage?.value ?: 0) },
                )
                else -> state.copy(
                    excluded = state.people.participants.map { it.id }.toSet() - single.shares.map { it.participantId.value }.toSet(),
                )
            }
        }
        val allocations = draft.feeAllocations
        state = when {
            allocations.any { it.mode == FeeAllocationMode.Custom } -> state.copy(
                feeMode = FeeSplitMode.Custom,
                feeInputs = allocations.associate { allocation ->
                    allocation.feeId.value to allocation.shares.associate { share ->
                        share.participantId.value to minorToInput(kotlin.math.abs(share.amount.value), digits)
                    }
                },
            )
            allocations.isNotEmpty() && allocations.all { it.mode == FeeAllocationMode.Equal } -> state.copy(feeMode = FeeSplitMode.Equal)
            else -> state
        }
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
            is SplitUiEvent.LineModeSelected -> state.updateLine(event.lineId) { it.copy(mode = event.mode) }
            is SplitUiEvent.ItemAssigneeToggled -> state.updateLine(event.lineId) { input ->
                input.copy(shared = if (event.personId in input.shared) input.shared - event.personId else input.shared + event.personId)
            }
            is SplitUiEvent.LineUnitsChanged -> {
                val quantity = state.lines.firstOrNull { it.id == event.lineId }?.quantity ?: 0
                val units = event.value.filter(Char::isDigit).take(MAX_UNIT_DIGITS)
                if (units.isNotEmpty() && units.toInt() > quantity) {
                    state
                } else {
                    state.updateLine(event.lineId) { it.copy(units = it.units + (event.personId to units)) }
                }
            }
            is SplitUiEvent.LineAmountChanged -> sanitizeAmount(event.value, state.fractionDigits)?.let { value ->
                state.updateLine(event.lineId) { it.copy(amounts = it.amounts + (event.personId to value)) }
            } ?: state
            is SplitUiEvent.LinePercentChanged -> sanitizePercent(event.value)?.let { value ->
                state.updateLine(event.lineId) { it.copy(percents = it.percents + (event.personId to value)) }
            } ?: state
            is SplitUiEvent.FeeModeSelected -> state.copy(
                feeMode = event.mode,
                // Custom amounts are typed in the same sheet; the other choices are one tap.
                sheet = if (event.mode == FeeSplitMode.Custom) state.sheet else null,
            )
            is SplitUiEvent.FeeAmountChanged -> sanitizeAmount(event.value, state.fractionDigits)?.let { value ->
                val current = state.feeInputs[event.feeId].orEmpty()
                state.copy(feeInputs = state.feeInputs + (event.feeId to current + (event.personId to value)))
            } ?: state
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
            lineInputs = state.lineInputs.mapValues { (_, input) ->
                input.copy(
                    shared = input.shared intersect ids,
                    units = input.units.filterKeys { it in ids },
                    amounts = input.amounts.filterKeys { it in ids },
                    percents = input.percents.filterKeys { it in ids },
                )
            },
            feeInputs = state.feeInputs.mapValues { (_, inputs) -> inputs.filterKeys { it in ids } },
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
                state.lineInputs.map { (lineId, input) -> ReceiptItemId(lineId) to input.toItemSplit(state.fractionDigits) }.toMap(),
            )
        }
        val receipt = state.receipt ?: return state
        val customFees = state.fees.associate { fee ->
            val sign = if (fee.amountMinor < 0) -1 else 1
            FeeId(fee.id) to state.feeInputs[fee.id].orEmpty().mapNotNull { (id, text) ->
                text.takeIf { it.isNotEmpty() }?.let { ParticipantId(id) to MoneyMinor(sign * AmountInput.toMinor(it, state.fractionDigits)) }
            }.toMap()
        }
        return state.copy(
            result = buildSplit.build(ExpenseSplitRequest(receipt, participants, payerId, method, state.feeMode, customFees)),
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
            ExpenseSplitError.ItemSplitsDoNotAddUp in errors -> SaveBlocker.ItemsUnfinished
            ExpenseSplitError.FeesDoNotAddUp in errors -> SaveBlocker.FeesLeft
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
        val payer = payerId(state.people) ?: return false
        val totalOnly = state.totalOnlyReceipt
        // Total-only allows only an equal split of everyone, so anyone left out means a priced line.
        val everyoneEqual = state.mode == SplitMode.Equally &&
            state.people.participants.all { state.isIncluded(it.id) } &&
            kept.size == state.people.participants.size
        draftRepository.saveDraft(
            if (totalOnly != null && everyoneEqual) {
                // Keeps the AI's descriptive items: the equal base share is the one priced line's split.
                draft.copy(
                    receipt = totalOnly,
                    participants = kept,
                    payerId = payer,
                    itemAssignments = emptyList(),
                    feeAllocations = result.feeAllocations,
                    baseAllocation = ExpenseBaseAllocation(
                        mode = ExpenseBaseAllocationMode.Equal,
                        shares = result.itemAssignments.single().shares.map { ExpenseBaseParticipantShare(it.participantId, it.amount) },
                    ),
                )
            } else {
                draft.copy(
                    receipt = state.receipt ?: draft.receipt,
                    participants = kept,
                    payerId = payer,
                    itemAssignments = result.itemAssignments,
                    feeAllocations = result.feeAllocations,
                    baseAllocation = null,
                )
            },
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

    /**
     * A total-only receipt (from Describe it) as one priced line named after the expense, so
     * every split mode works on it. Its descriptive items are folded into the line's name.
     */
    private fun Receipt.asPricedLine(): Receipt {
        val base = MoneyMinor(total.value - fees.sumOf { it.amount.value })
        val described = descriptiveItems.joinToString { it.name }
        val name = (if (described.isBlank()) merchantName else "$merchantName: $described").take(MAX_LINE_NAME_LENGTH)
        return copy(
            items = listOf(ReceiptItem(ReceiptItemId(TOTAL_LINE_ID), name, Quantity(1), base, base)),
            subtotal = base,
            pricingMode = ExpensePricingMode.Itemized,
            descriptiveItems = emptyList(),
        )
    }

    private fun SplitUiState.updateLine(lineId: String, change: (LineSplitInput) -> LineSplitInput): SplitUiState =
        copy(lineInputs = lineInputs + (lineId to change(lineInput(lineId))))

    private fun LineSplitInput.toItemSplit(digits: Int): ItemSplit = when (mode) {
        LineMode.Shared -> ItemSplit.Shared(shared.mapTo(mutableSetOf(), ::ParticipantId))
        LineMode.Units -> ItemSplit.Units(
            units.mapNotNull { (id, text) -> text.toIntOrNull()?.let { ParticipantId(id) to it } }.toMap(),
        )
        LineMode.Amount -> ItemSplit.Amounts(
            amounts.filterValues { it.isNotEmpty() }.map { (id, text) -> ParticipantId(id) to MoneyMinor(AmountInput.toMinor(text, digits)) }.toMap(),
        )
        LineMode.Percent -> ItemSplit.Percentages(
            percents.mapNotNull { (id, text) -> percentToBasisPoints(text)?.let { ParticipantId(id) to PercentageBasisPoints(it) } }.toMap(),
        )
    }

    private fun ItemAssignment.toLineInput(digits: Int): LineSplitInput = when (mode) {
        ItemAssignmentMode.Full, ItemAssignmentMode.SharedEqual ->
            LineSplitInput(LineMode.Shared, shared = shares.mapTo(mutableSetOf()) { it.participantId.value })
        ItemAssignmentMode.ByUnits ->
            LineSplitInput(LineMode.Units, units = shares.associate { it.participantId.value to (it.quantity?.value ?: 0).toString() })
        ItemAssignmentMode.CustomAmount ->
            LineSplitInput(LineMode.Amount, amounts = shares.associate { it.participantId.value to minorToInput(it.amount.value, digits) })
        ItemAssignmentMode.Percentage ->
            LineSplitInput(LineMode.Percent, percents = shares.associate { it.participantId.value to formatBasisPoints(it.percentage?.value ?: 0) })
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
        private const val MAX_UNIT_DIGITS = 4
        private const val MAX_LINE_NAME_LENGTH = 80
        private const val TOTAL_LINE_ID = "total"

        /** "12.50" for 1250 minor units with 2 decimals; the shape the amount fields use. */
        fun minorToInput(minor: Long, digits: Int): String =
            java.math.BigDecimal.valueOf(minor, digits).toPlainString()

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
