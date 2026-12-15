package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.ExpenseSplitResult
import com.dps.setry.domain.expense.api.FeeAllocationMode
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.expense.api.FinalExpenseValidationResult
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantValidationResult
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptFee
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId
import com.dps.setry.domain.receipt.api.ReceiptValidationResult
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultBuildExpenseSplitUseCaseTest {
    private val useCase = DefaultBuildExpenseSplitUseCase()

    private val you = participant("you", 0)
    private val ana = participant("ana", 1)
    private val ben = participant("ben", 2)
    private val people = listOf(you, ana, ben)

    @Test
    fun `equal split of a typed total gives remainder cents to the payer first`() {
        val result = build(typedTotal(1_000), ExpenseSplitMethod.Equal(ids(you, ana, ben)), payer = ana)

        assertTotals(result, you to 333, ana to 334, ben to 333)
        assertEquals(MoneyMinor.Zero, result.leftToAssign)
        assertSaves(typedTotal(1_000), result, payer = ana)
    }

    @Test
    fun `people left out of an equal split pay nothing`() {
        val result = build(typedTotal(8_400), ExpenseSplitMethod.Equal(ids(you, ana)))

        assertTotals(result, you to 4_200, ana to 4_200, ben to 0)
        assertEquals(listOf(you.id, ana.id), result.itemAssignments.single().shares.map { it.participantId })
    }

    @Test
    fun `equal split with nobody included blocks save`() {
        val result = build(typedTotal(1_000), ExpenseSplitMethod.Equal(emptySet()))

        assertEquals(setOf(ExpenseSplitError.NobodyIncluded), result.errors)
    }

    @Test
    fun `equal split shares every receipt line and fees by what each person ordered`() {
        val receipt = receipt(
            items = listOf(item("pasta", 2_200), item("steak", 2_800)),
            fees = listOf(fee("tip", FeeType.Tip, 1_000)),
        )

        val result = build(receipt, ExpenseSplitMethod.Equal(ids(you, ana)))

        assertTotals(result, you to 3_000, ana to 3_000, ben to 0)
        assertEquals(FeeAllocationMode.Proportional, result.feeAllocations.single().mode)
        assertSaves(receipt, result)
    }

    @Test
    fun `amount split reports what is left and becomes valid at zero`() {
        val under = build(typedTotal(8_400), amounts(you to 4_000, ana to 2_000))
        assertEquals(MoneyMinor(2_400), under.leftToAssign)
        assertEquals(setOf(ExpenseSplitError.AmountsDoNotMatchTotal), under.errors)
        assertTotals(under, you to 4_000, ana to 2_000, ben to 0)

        val exact = build(typedTotal(8_400), amounts(you to 4_000, ana to 2_000, ben to 2_400))
        assertTrue(exact.isValid)
        assertSaves(typedTotal(8_400), exact)
    }

    @Test
    fun `percent split uses basis points and reports what is left`() {
        val partial = build(typedTotal(8_400), percentages(you to 4_000, ana to 2_000))
        assertEquals(4_000, partial.leftBasisPoints)
        assertTotals(partial, you to 3_360, ana to 1_680, ben to 0)
        assertFalse(partial.isValid)

        val full = build(typedTotal(8_400), percentages(you to 4_000, ana to 3_000, ben to 3_000))
        assertEquals(0, full.leftBasisPoints)
        assertEquals(ItemAssignmentMode.Percentage, full.itemAssignments.single().mode)
        assertSaves(typedTotal(8_400), full)
    }

    @Test
    fun `amount and percent splits need a single line`() {
        val receipt = receipt(items = listOf(item("pasta", 2_200), item("steak", 2_800)))

        val result = build(receipt, amounts(you to 5_000))

        assertEquals(setOf(ExpenseSplitError.NeedsSingleLine), result.errors)
    }

    @Test
    fun `item split shares each line between its people`() {
        val receipt = receipt(
            items = listOf(item("pasta", 2_200), item("lemonade", 1_000), item("tiramisu", 801)),
            fees = listOf(fee("tax", FeeType.Tax, 400)),
        )
        val result = build(
            receipt,
            ExpenseSplitMethod.Items(
                mapOf(
                    ReceiptItemId("pasta") to ids(you),
                    ReceiptItemId("lemonade") to ids(you, ben),
                    ReceiptItemId("tiramisu") to ids(ana, ben),
                ),
            ),
            payer = ben,
        )

        // Items: you 2200 + 500, ana 400, ben 500 + 401 (payer gets the tiramisu cent).
        // Tax 400 by what each ordered (2700 / 400 / 901 of 4001).
        assertTrue(result.isValid)
        assertEquals(ItemAssignmentMode.Full, result.itemAssignments.first().mode)
        assertEquals(receipt.total, MoneyMinor(result.totals.sumOf { it.amount.value }))
        assertSaves(receipt, result, payer = ben)
    }

    @Test
    fun `unassigned lines block save and count as left`() {
        val receipt = receipt(items = listOf(item("pasta", 2_200), item("steak", 2_800)))

        val result = build(receipt, ExpenseSplitMethod.Items(mapOf(ReceiptItemId("pasta") to ids(you))))

        assertEquals(setOf(ExpenseSplitError.UnassignedItems), result.errors)
        assertEquals(setOf(ReceiptItemId("steak")), result.unassignedItemIds)
        assertEquals(MoneyMinor(2_800), result.leftToAssign)
        assertTrue(result.feeAllocations.isEmpty())
    }

    @Test
    fun `fees can be split equally between the people who ordered`() {
        val receipt = receipt(
            items = listOf(item("pasta", 2_200), item("salad", 800)),
            fees = listOf(fee("service", FeeType.ServiceFee, 301)),
        )

        val result = build(
            receipt,
            ExpenseSplitMethod.Items(mapOf(ReceiptItemId("pasta") to ids(you), ReceiptItemId("salad") to ids(ana))),
            feeMode = FeeSplitMode.Equal,
        )

        assertTotals(result, you to 2_351, ana to 950, ben to 0)
        assertSaves(receipt, result)
    }

    @Test
    fun `discounts lower each person's share`() {
        val receipt = receipt(
            items = listOf(item("pasta", 2_000), item("salad", 1_000)),
            fees = listOf(fee("promo", FeeType.Discount, -300)),
        )

        val result = build(
            receipt,
            ExpenseSplitMethod.Items(mapOf(ReceiptItemId("pasta") to ids(you), ReceiptItemId("salad") to ids(ana))),
        )

        assertTotals(result, you to 1_800, ana to 900, ben to 0)
        assertSaves(receipt, result)
    }

    private fun build(
        receipt: Receipt,
        method: ExpenseSplitMethod,
        payer: Participant = you,
        feeMode: FeeSplitMode = FeeSplitMode.ByItems,
    ): ExpenseSplitResult = useCase.build(ExpenseSplitRequest(receipt, people, payer.id, method, feeMode))

    /** The result must pass the same checks as Save. */
    private fun assertSaves(receipt: Receipt, result: ExpenseSplitResult, payer: Participant = you) {
        val draft = ExpenseDraft(
            id = ExpenseDraftId("draft"),
            receipt = receipt,
            participants = people,
            payerId = payer.id,
            itemAssignments = result.itemAssignments,
            feeAllocations = result.feeAllocations,
        )
        val validation = DefaultValidateExpenseBeforeSaveUseCase(
            validateReceipt = AlwaysValidReceipt,
            validateParticipants = AlwaysValidParticipants,
            validateItemAssignments = DefaultValidateItemAssignmentsUseCase(),
            allocateFees = DefaultAllocateFeesUseCase(),
            calculateSummary = DefaultCalculateExpenseSummaryUseCase(),
        ).validateAndBuildPayload(draft)
        assertTrue(validation.toString(), validation is FinalExpenseValidationResult.Valid)
    }

    private fun assertTotals(result: ExpenseSplitResult, vararg expected: Pair<Participant, Long>) {
        assertEquals(
            expected.associate { (p, amount) -> p.id to MoneyMinor(amount) },
            result.totals.associate { it.participantId to it.amount },
        )
    }

    private fun ids(vararg participants: Participant): Set<ParticipantId> = participants.map { it.id }.toSet()

    private fun amounts(vararg values: Pair<Participant, Long>) =
        ExpenseSplitMethod.Amounts(values.associate { (p, v) -> p.id to MoneyMinor(v) })

    private fun percentages(vararg values: Pair<Participant, Int>) =
        ExpenseSplitMethod.Percentages(values.associate { (p, v) -> p.id to PercentageBasisPoints(v) })

    private fun typedTotal(total: Long) = receipt(items = listOf(item("total", total)))

    private fun receipt(items: List<ReceiptItem>, fees: List<ReceiptFee> = emptyList()): Receipt {
        val subtotal = items.sumOf { it.totalPrice.value }
        return Receipt(
            merchantName = "Dinner",
            currencyCode = CurrencyCode("USD"),
            items = items,
            fees = fees,
            total = MoneyMinor(subtotal + fees.sumOf { it.amount.value }),
            subtotal = MoneyMinor(subtotal),
        )
    }

    private fun item(id: String, price: Long) = ReceiptItem(
        id = ReceiptItemId(id),
        name = id,
        quantity = Quantity(1),
        unitPrice = MoneyMinor(price),
        totalPrice = MoneyMinor(price),
    )

    private fun fee(id: String, type: FeeType, amount: Long) = ReceiptFee(FeeId(id), type, id, MoneyMinor(amount))

    private fun participant(id: String, order: Int) = Participant(ParticipantId(id), id, order, isSavedLocalName = false)

    private object AlwaysValidReceipt : ValidateReceiptUseCase {
        override fun validate(receipt: Receipt): ReceiptValidationResult = ReceiptValidationResult.Valid
    }

    private object AlwaysValidParticipants : ValidateParticipantsUseCase {
        override fun validate(participants: List<Participant>, payerId: ParticipantId) = ParticipantValidationResult.Valid
    }
}
