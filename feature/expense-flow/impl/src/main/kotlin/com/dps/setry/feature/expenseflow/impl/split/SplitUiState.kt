package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.domain.expense.api.ExpenseSplitResult
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.feature.expenseflow.impl.amount.AmountInput
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiEvent
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiState

/** The four ways to split on the v2 Split screen (Figma ui v2 › 11, 12, 14). */
enum class SplitMode { Equally, Amount, Percent, Items }

/** How one line is split in its sheet on the Items segment. */
enum class LineMode { Shared, Units, Amount, Percent }

data class SplitLine(
    val id: String,
    val name: String,
    val quantity: Int,
    val priceMinor: Long,
)

data class SplitFee(
    val id: String,
    val label: String,
    /** Negative for discounts. */
    val amountMinor: Long,
)

/** The inputs of one line's sheet; only the ones for [mode] count. */
data class LineSplitInput(
    val mode: LineMode = LineMode.Shared,
    val shared: Set<String> = emptySet(),
    val units: Map<String, String> = emptyMap(),
    val amounts: Map<String, String> = emptyMap(),
    val percents: Map<String, String> = emptyMap(),
)

data class SplitUiState(
    val isLoading: Boolean = true,
    val missingDraft: Boolean = false,
    /** The draft's receipt; the split is rebuilt from it on every change. */
    val receipt: Receipt? = null,
    /** The AI's total-only receipt, kept so an everyone-equal split saves as it came. */
    val totalOnlyReceipt: Receipt? = null,
    val currencyCode: String = "USD",
    val totalMinor: Long = 0,
    val lines: List<SplitLine> = emptyList(),
    val fees: List<SplitFee> = emptyList(),
    /** People, payer and the Add people search live in the shared people state. */
    val people: ChoosePeopleUiState = ChoosePeopleUiState(),
    val mode: SplitMode = SplitMode.Equally,
    val excluded: Set<String> = emptySet(),
    val amountInputs: Map<String, String> = emptyMap(),
    val percentInputs: Map<String, String> = emptyMap(),
    val lineInputs: Map<String, LineSplitInput> = emptyMap(),
    val feeMode: FeeSplitMode = FeeSplitMode.ByItems,
    /** Custom fee amounts typed per fee and person; discounts are typed as positive credits. */
    val feeInputs: Map<String, Map<String, String>> = emptyMap(),
    val result: ExpenseSplitResult? = null,
    val sheet: SplitSheet? = null,
    val isSaving: Boolean = false,
    val saveBlocker: SaveBlocker? = null,
    val saveError: String? = null,
    val pendingGuestConversions: List<GuestConversion> = emptyList(),
) {
    /** All four, as in Figma. On a receipt, Amount and Percent cover the whole bill. */
    val modes: List<SplitMode> get() = SplitMode.entries

    val hasFees: Boolean get() = fees.isNotEmpty()
    val feeTotalMinor: Long get() = fees.sumOf { it.amountMinor }

    /** Fees follow the items on Equally and Items; Amount and Percent already include them. */
    val showsFeeLine: Boolean get() = hasFees && (mode == SplitMode.Equally || mode == SplitMode.Items)

    val fractionDigits: Int get() = AmountInput.fractionDigits(currencyCode)

    fun isIncluded(personId: String): Boolean = personId !in excluded

    fun totalFor(personId: String): Long =
        result?.totals?.firstOrNull { it.participantId.value == personId }?.amount?.value ?: 0

    fun lineInput(lineId: String): LineSplitInput = lineInputs[lineId] ?: LineSplitInput()

    /** People with money on a line, for its avatars. */
    fun peopleOnLine(lineId: String): Set<String> = result?.itemAssignments
        ?.firstOrNull { it.receiptItemId.value == lineId }
        ?.shares?.filter { it.amount.value > 0 || (it.quantity?.value ?: 0) > 0 }
        ?.mapTo(mutableSetOf()) { it.participantId.value }
        .orEmpty()
}

sealed interface SplitSheet {
    data object Payer : SplitSheet
    data object AddPeople : SplitSheet
    data object Fees : SplitSheet
    data class Item(val lineId: String) : SplitSheet
}

/** Why Save is blocked; shown above the button after a tap. */
enum class SaveBlocker { NeedsAnotherPerson, NobodyIncluded, AmountsLeft, PercentLeft, ItemsLeft, ItemsUnfinished, FeesLeft, Invalid }

data class GuestConversion(val participantId: String, val name: String)

sealed interface SplitUiEvent {
    data class ModeSelected(val mode: SplitMode) : SplitUiEvent
    data class IncludedToggled(val personId: String) : SplitUiEvent
    data class AmountChanged(val personId: String, val value: String) : SplitUiEvent
    data class PercentChanged(val personId: String, val value: String) : SplitUiEvent
    data class LineModeSelected(val lineId: String, val mode: LineMode) : SplitUiEvent
    data class ItemAssigneeToggled(val lineId: String, val personId: String) : SplitUiEvent
    data class LineUnitsChanged(val lineId: String, val personId: String, val value: String) : SplitUiEvent
    data class LineAmountChanged(val lineId: String, val personId: String, val value: String) : SplitUiEvent
    data class LinePercentChanged(val lineId: String, val personId: String, val value: String) : SplitUiEvent
    data class FeeModeSelected(val mode: FeeSplitMode) : SplitUiEvent
    data class FeeAmountChanged(val feeId: String, val personId: String, val value: String) : SplitUiEvent
    data class OpenSheet(val sheet: SplitSheet) : SplitUiEvent
    data object SheetDismissed : SplitUiEvent
    data class PayerSelected(val personId: String) : SplitUiEvent
    /** Add people sheet actions, handled by the shared people presenter. */
    data class People(val event: ChoosePeopleUiEvent) : SplitUiEvent
    data object SaveClick : SplitUiEvent
    data object GuestConversionConfirmed : SplitUiEvent
    data object GuestConversionDismissed : SplitUiEvent
    data object BackClick : SplitUiEvent
}

internal val ParticipantSource.isYou: Boolean get() = this == ParticipantSource.SELF
