package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.FeeAllocationValidationError
import com.dps.setry.domain.expense.api.FeeParticipantShare
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.ReceiptFee
import com.dps.setry.domain.receipt.api.ReceiptItemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAllocateFeesUseCaseTest {
    private val useCase = DefaultAllocateFeesUseCase()
    private val payerId = ParticipantId("p1")

    @Test
    fun `equal allocation distributes remainder cents deterministically`() {
        val allocation = useCase.allocateEqual(fee(amount = 1_001), participants(), ParticipantId("p3"))

        assertEquals(MoneyMinor(334), allocation.shares[0].amount)
        assertEquals(MoneyMinor(333), allocation.shares[1].amount)
        assertEquals(MoneyMinor(334), allocation.shares[2].amount)
    }

    @Test
    fun `proportional allocation uses item subtotal by participant`() {
        val allocation = useCase.allocateProportional(
            fee = fee(amount = 300),
            participants = participants().take(2),
            itemAssignments = listOf(
                assignment("item-1", "p1", 1_000),
                assignment("item-2", "p2", 2_000),
                assignment("item-3", "p3", 3_000)
            ),
            payerId = payerId,
        )

        assertEquals(MoneyMinor(100), allocation.shares[0].amount)
        assertEquals(MoneyMinor(200), allocation.shares[1].amount)
    }

    @Test
    fun `proportional allocation distributes remainder cents to exact fee total`() {
        val allocation = useCase.allocateProportional(
            fee = fee(amount = 1_001),
            participants = participants(),
            itemAssignments = listOf(
                assignment("item-1", "p1", 1_000),
                assignment("item-2", "p2", 1_000),
                assignment("item-3", "p3", 1_000),
            ),
            payerId = payerId,
        )

        assertEquals(1_001, allocation.shares.sumOf { share -> share.amount.value })
        assertEquals(MoneyMinor(334), allocation.shares[0].amount)
        assertEquals(MoneyMinor(334), allocation.shares[1].amount)
        assertEquals(MoneyMinor(333), allocation.shares[2].amount)
    }

    @Test
    fun `proportional allocation falls back to equal shares when item subtotals are unavailable`() {
        val allocation = useCase.allocateProportional(
            fee = fee(amount = 1_001),
            participants = participants(),
            itemAssignments = emptyList(),
            payerId = payerId,
        )

        assertEquals(1_001, allocation.shares.sumOf { share -> share.amount.value })
        assertEquals(MoneyMinor(334), allocation.shares[0].amount)
        assertEquals(MoneyMinor(334), allocation.shares[1].amount)
        assertEquals(MoneyMinor(333), allocation.shares[2].amount)
    }

    @Test
    fun `custom allocation validates exact totals`() {
        val result = useCase.validateCustom(
            fee = fee(amount = 300),
            participants = participants().take(2),
            shares = listOf(
                FeeParticipantShare(ParticipantId("p1"), MoneyMinor(100)),
                FeeParticipantShare(ParticipantId("p2"), MoneyMinor(150)),
            ),
        )

        assertTrue(FeeAllocationValidationError.AmountTotalMismatch in result.errors)
    }

    @Test
    fun `discount allocation preserves negative sign and deterministic remainder`() {
        val allocation = useCase.allocateEqual(
            fee = ReceiptFee(FeeId("discount"), FeeType.Discount, "Coupon", MoneyMinor(-101)),
            participants = participants().take(2),
            payerId = payerId,
        )

        assertEquals(listOf(-51L, -50L), allocation.shares.map { it.amount.value })
        assertTrue(
            useCase.validateCustom(
                ReceiptFee(FeeId("discount"), FeeType.Discount, "Coupon", MoneyMinor(-101)),
                participants().take(2),
                allocation.shares,
            ).isValid,
        )
    }

    private fun fee(amount: Long): ReceiptFee = ReceiptFee(
        id = FeeId("fee-1"),
        type = FeeType.Tax,
        label = "Tax",
        amount = MoneyMinor(amount),
    )

    private fun participants(): List<Participant> = listOf(
        Participant(ParticipantId("p1"), "Anna", 0),
        Participant(ParticipantId("p2"), "Ben", 1),
        Participant(ParticipantId("p3"), "Chris", 2),
    )

    private fun assignment(itemId: String, participantId: String, amount: Long): ItemAssignment {
        return ItemAssignment(
            receiptItemId = ReceiptItemId(itemId),
            mode = ItemAssignmentMode.Full,
            shares = listOf(
                ItemParticipantShare(ParticipantId(participantId), MoneyMinor(amount)),
            ),
        )
    }
}
