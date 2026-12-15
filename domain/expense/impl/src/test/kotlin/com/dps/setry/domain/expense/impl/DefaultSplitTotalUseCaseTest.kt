package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.expense.api.TotalSplitError
import com.dps.setry.domain.expense.api.TotalSplitMethod
import com.dps.setry.domain.expense.api.TotalSplitRequest
import com.dps.setry.domain.expense.api.TotalSplitResult
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSplitTotalUseCaseTest {
    private val useCase = DefaultSplitTotalUseCase()
    private val validateAssignments = DefaultValidateItemAssignmentsUseCase()

    private val ana = participant("ana", creationOrder = 0)
    private val ben = participant("ben", creationOrder = 1)
    private val cleo = participant("cleo", creationOrder = 2)
    private val people = listOf(ana, ben, cleo)

    @Test
    fun `equal split gives the remainder cent to the payer first`() {
        val result = split(1_000, payer = cleo, method = TotalSplitMethod.Equal)

        assertAmounts(result, ana to 333, ben to 333, cleo to 334)
        assertEquals(ItemAssignmentMode.SharedEqual, result.itemMode)
        assertEquals(MoneyMinor.Zero, result.leftToAssign)
        assertTrue(result.isValid)
        assertPassesItemValidation(result, total = 1_000)
    }

    @Test
    fun `equal split without the payer gives remainder cents by creation order`() {
        val outsidePayer = participant("payer", creationOrder = 3)

        val result = split(1_002, payer = outsidePayer, method = TotalSplitMethod.Equal, participants = listOf(cleo, ben, ana))

        assertAmounts(result, cleo to 334, ben to 334, ana to 334)
        val fourCents = split(1_001, payer = outsidePayer, method = TotalSplitMethod.Equal, participants = listOf(cleo, ben, ana))
        assertAmounts(fourCents, cleo to 333, ben to 334, ana to 334)
    }

    @Test
    fun `equal split keeps request order for display`() {
        val result = split(900, payer = ana, method = TotalSplitMethod.Equal, participants = listOf(cleo, ana, ben))

        assertEquals(listOf(cleo.id, ana.id, ben.id), result.shares.map { it.participantId })
    }

    @Test
    fun `equal split for one person is a full assignment`() {
        val result = split(1_250, payer = ana, method = TotalSplitMethod.Equal, participants = listOf(ana))

        assertEquals(ItemAssignmentMode.Full, result.itemMode)
        assertAmounts(result, ana to 1_250)
        assertPassesItemValidation(result, total = 1_250)
    }

    @Test
    fun `equal split of one cent between three people stays valid`() {
        val result = split(1, payer = ben, method = TotalSplitMethod.Equal)

        assertAmounts(result, ana to 0, ben to 1, cleo to 0)
        assertEquals(ItemAssignmentMode.Full, result.itemMode)
        assertPassesItemValidation(result, total = 1)
    }

    @Test
    fun `amount split that matches the total is valid and drops zero shares`() {
        val result = split(
            total = 2_000,
            payer = ana,
            method = TotalSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(1_500), ben.id to MoneyMinor(500))),
        )

        assertTrue(result.isValid)
        assertEquals(ItemAssignmentMode.CustomAmount, result.itemMode)
        assertAmounts(result, ana to 1_500, ben to 500, cleo to 0)
        assertEquals(MoneyMinor.Zero, result.leftToAssign)
        val assignment = assertPassesItemValidation(result, total = 2_000)
        assertEquals(listOf(ana.id, ben.id), assignment.shares.map { it.participantId })
    }

    @Test
    fun `amount split under the total shows what is left and blocks save`() {
        val result = split(
            total = 2_000,
            payer = ana,
            method = TotalSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(1_200))),
        )

        assertEquals(MoneyMinor(800), result.leftToAssign)
        assertEquals(setOf(TotalSplitError.AmountsDoNotMatchTotal), result.errors)
        assertNull(result.toItemAssignment(ITEM_ID))
    }

    @Test
    fun `amount split over the total shows a negative amount left`() {
        val result = split(
            total = 2_000,
            payer = ana,
            method = TotalSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(1_500), ben.id to MoneyMinor(700))),
        )

        assertEquals(MoneyMinor(-200), result.leftToAssign)
        assertFalse(result.isValid)
    }

    @Test
    fun `negative amount blocks save`() {
        val result = split(
            total = 1_000,
            payer = ana,
            method = TotalSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(1_200), ben.id to MoneyMinor(-200))),
        )

        assertEquals(setOf(TotalSplitError.NegativeAmount), result.errors)
    }

    @Test
    fun `amount for someone not in the split blocks save`() {
        val result = split(
            total = 1_000,
            payer = ana,
            method = TotalSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(1_000), ParticipantId("ghost") to MoneyMinor.Zero)),
        )

        assertEquals(setOf(TotalSplitError.UnknownParticipant), result.errors)
    }

    @Test
    fun `percentage split gives the remainder cent to the payer first`() {
        val result = split(
            total = 1_000,
            payer = ben,
            method = percentages(ana to 3_333, ben to 3_333, cleo to 3_334),
        )

        assertTrue(result.isValid)
        assertEquals(ItemAssignmentMode.Percentage, result.itemMode)
        assertAmounts(result, ana to 333, ben to 334, cleo to 333)
        assertEquals(0, result.leftBasisPoints)
        assertPassesItemValidation(result, total = 1_000)
    }

    @Test
    fun `percentage split uses basis points`() {
        val result = split(
            total = 1_001,
            payer = cleo,
            method = percentages(ana to 2_500, ben to 7_500),
        )

        // 250.25 and 750.75 floor to 250 and 750; the payer shares nothing, so the
        // remainder cent goes by creation order.
        assertAmounts(result, ana to 251, ben to 750, cleo to 0)
        assertEquals(PercentageBasisPoints(2_500), result.shares.first().percentage)
        assertPassesItemValidation(result, total = 1_001)
    }

    @Test
    fun `percentage split under 100 percent shows what is left and blocks save`() {
        val result = split(
            total = 1_000,
            payer = ana,
            method = percentages(ana to 5_000, ben to 2_500),
        )

        assertEquals(2_500, result.leftBasisPoints)
        assertAmounts(result, ana to 500, ben to 250, cleo to 0)
        assertEquals(MoneyMinor(250), result.leftToAssign)
        assertEquals(setOf(TotalSplitError.PercentagesDoNotAddUp), result.errors)
        assertNull(result.toItemAssignment(ITEM_ID))
    }

    @Test
    fun `percentage split over 100 percent shows a negative percentage left`() {
        val result = split(
            total = 1_000,
            payer = ana,
            method = percentages(ana to 6_000, ben to 6_000),
        )

        assertEquals(-2_000, result.leftBasisPoints)
        assertFalse(result.isValid)
    }

    @Test
    fun `percentage share that rounds to zero cents stays in the assignment`() {
        val result = split(
            total = 10,
            payer = ana,
            method = percentages(ana to 9_999, ben to 1),
        )

        assertAmounts(result, ana to 10, ben to 0, cleo to 0)
        val assignment = assertPassesItemValidation(result, total = 10)
        assertEquals(listOf(ana.id, ben.id), assignment.shares.map { it.participantId })
    }

    @Test
    fun `zero total blocks save`() {
        val result = split(0, payer = ana, method = TotalSplitMethod.Equal)

        assertEquals(setOf(TotalSplitError.TotalNotPositive), result.errors)
    }

    @Test
    fun `no people blocks save`() {
        val result = split(1_000, payer = ana, method = TotalSplitMethod.Equal, participants = emptyList())

        assertEquals(setOf(TotalSplitError.NoParticipants), result.errors)
        assertEquals(MoneyMinor(1_000), result.leftToAssign)
    }

    private fun split(
        total: Long,
        payer: Participant,
        method: TotalSplitMethod,
        participants: List<Participant> = people,
    ): TotalSplitResult = useCase.split(
        TotalSplitRequest(
            total = MoneyMinor(total),
            participants = participants,
            payerId = payer.id,
            method = method,
        ),
    )

    private fun percentages(vararg points: Pair<Participant, Int>) = TotalSplitMethod.Percentages(
        points.associate { (participant, value) -> participant.id to PercentageBasisPoints(value) },
    )

    private fun assertAmounts(result: TotalSplitResult, vararg expected: Pair<Participant, Long>) {
        assertEquals(
            expected.associate { (participant, amount) -> participant.id to MoneyMinor(amount) },
            result.shares.associate { it.participantId to it.amount },
        )
    }

    /** The typed total is saved as one priced line; its assignment must pass the save checks. */
    private fun assertPassesItemValidation(result: TotalSplitResult, total: Long): ItemAssignment {
        val assignment = requireNotNull(result.toItemAssignment(ITEM_ID))
        val item = ReceiptItem(
            id = ITEM_ID,
            name = "Dinner",
            quantity = Quantity(1),
            unitPrice = MoneyMinor(total),
            totalPrice = MoneyMinor(total),
        )
        val validation = validateAssignments.validate(listOf(item), people, listOf(assignment))
        assertTrue(validation.errors.toString(), validation.isValid)
        return assignment
    }

    private fun participant(id: String, creationOrder: Int) = Participant(
        id = ParticipantId(id),
        name = id.replaceFirstChar { it.uppercase() },
        creationOrder = creationOrder,
        isSavedLocalName = false,
    )

    private companion object {
        val ITEM_ID = ReceiptItemId("total")
    }
}
