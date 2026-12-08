package com.dps.setry.feature.expenseflow.impl.manualentry

import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.Receipt

/**
 * TEMPORARY: prefills "Enter manually" with the recording's demo dinner so the Fees screen can be
 * reached with three taps on Continue. Set to false (or delete this file and its two call sites) to
 * get the normal empty form back.
 */
internal const val DEMO_MANUAL_EXPENSE_ENABLED = true

private const val DEMO_PASTA_ID = "item-1"
private const val DEMO_PIZZA_ID = "item-2"
private val DEMO_ME = ParticipantId("demo-me")
private val DEMO_MAYA = ParticipantId("demo-maya")
private val DEMO_BEN = ParticipantId("demo-ben")

/** Pasta €20 and pizza €15, plus a €10 tip: €45 in total. */
internal fun demoManualReceiptEntryState(): ManualReceiptEntryUiState = ManualReceiptEntryUiState(
    currencyCode = "EUR",
    items = listOf(
        ManualReceiptItemUiState(id = DEMO_PASTA_ID, name = "Pasta", unitPriceAmount = "20.00", amount = "20.00"),
        ManualReceiptItemUiState(id = DEMO_PIZZA_ID, name = "Pizza", unitPriceAmount = "15.00", amount = "15.00"),
    ),
    fees = listOf(
        ManualReceiptFeeUiState(id = "fee-1", type = FeeType.Tip, label = "Tip", amount = "10.00"),
    ),
)

/** People, payer and assignments for the demo receipt, or null once the user has changed the items. */
internal data class DemoPeople(
    val participants: List<Participant>,
    val payerId: ParticipantId,
    val itemAssignments: List<ItemAssignment>,
)

internal fun demoPeopleFor(receipt: Receipt): DemoPeople? {
    val pasta = receipt.items.singleOrNull { item -> item.id.value == DEMO_PASTA_ID && item.name == "Pasta" }
    val pizza = receipt.items.singleOrNull { item -> item.id.value == DEMO_PIZZA_ID && item.name == "Pizza" }
    if (pasta == null || pizza == null || receipt.items.size != 2) return null

    // Order matters: Me, Maya, Ben is the creation order the recording relies on. Ben paid and ate nothing.
    return DemoPeople(
        participants = listOf(
            Participant(id = DEMO_ME, name = "Me", creationOrder = 0, isSavedLocalName = false),
            Participant(id = DEMO_MAYA, name = "Maya", creationOrder = 1, isSavedLocalName = false),
            Participant(id = DEMO_BEN, name = "Ben", creationOrder = 2, isSavedLocalName = false),
        ),
        payerId = DEMO_BEN,
        itemAssignments = listOf(
            ItemAssignment(pasta.id, ItemAssignmentMode.Full, listOf(ItemParticipantShare(DEMO_ME, pasta.totalPrice))),
            ItemAssignment(pizza.id, ItemAssignmentMode.Full, listOf(ItemParticipantShare(DEMO_MAYA, pizza.totalPrice))),
        ),
    )
}
