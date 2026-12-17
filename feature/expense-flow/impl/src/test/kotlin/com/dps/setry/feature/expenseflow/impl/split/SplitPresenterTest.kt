package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.ExpenseDraft
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.expense.api.ExpenseBaseAllocationMode
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.ExpenseSplitResult
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.expense.api.ItemSplit
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.expense.api.ParticipantSplitTotal
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantValidationResult
import com.dps.setry.domain.participant.api.SavedParticipantName
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.DescriptiveExpenseItem
import com.dps.setry.domain.receipt.api.ExpensePricingMode
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.ReceiptFee
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeoplePresenter
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitPresenterTest {
    private val ana = Participant(ParticipantId("ana"), "Ana", 0, isSavedLocalName = false)
    private val ben = Participant(ParticipantId("ben"), "Ben", 1, isSavedLocalName = false)
    private val cleo = Participant(ParticipantId("cleo"), "Cleo", 2, isSavedLocalName = false)

    @Test
    fun `amount input keeps digits and the currency's decimal places`() {
        assertEquals("12.5", SplitPresenter.sanitizeAmount("12,5", 2))
        assertNull(SplitPresenter.sanitizeAmount("12.555", 2))
        assertNull(SplitPresenter.sanitizeAmount("1.2.3", 2))
        assertNull(SplitPresenter.sanitizeAmount("12.5", 0))
        assertEquals("1200", SplitPresenter.sanitizeAmount("$1200", 0))
    }

    @Test
    fun `percent input becomes basis points and stops at 100`() {
        assertEquals(4_000, SplitPresenter.percentToBasisPoints("40"))
        assertEquals(3_333, SplitPresenter.percentToBasisPoints("33.33"))
        assertEquals(50, SplitPresenter.percentToBasisPoints(".5"))
        assertEquals("100", SplitPresenter.sanitizePercent("100"))
        assertNull(SplitPresenter.sanitizePercent("100.01"))
        assertNull(SplitPresenter.sanitizePercent("12.345"))
    }

    @Test
    fun `a typed total starts as an equal split of everyone`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400))))

        val state = fixture.presenter.load()

        assertEquals(SplitMode.Equally, state.mode)
        assertEquals(SplitMode.entries, state.modes)
        assertEquals(ExpenseSplitMethod.Equal(setOf(ana.id, ben.id, cleo.id)), fixture.build.last.method)
    }

    @Test
    fun `a receipt with several lines starts on Items with its saved assignments`() = runBlocking {
        val assignment = ItemAssignment(ReceiptItemId("pasta"), ItemAssignmentMode.Full, listOf(ItemParticipantShare(ben.id, MoneyMinor(2_200))))
        val fixture = Fixture(
            draft(lines = listOf(line("pasta", 2_200), line("steak", 2_800)), assignments = listOf(assignment)),
        )

        val state = fixture.presenter.load()

        assertEquals(SplitMode.Items, state.mode)
        assertEquals(LineSplitInput(LineMode.Shared, shared = setOf("ben")), state.lineInput("pasta"))
    }

    @Test
    fun `unticking a person leaves them out of the equal split`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400))))

        fixture.presenter.reduce(fixture.presenter.load(), SplitUiEvent.IncludedToggled("cleo"))

        assertEquals(ExpenseSplitMethod.Equal(setOf(ana.id, ben.id)), fixture.build.last.method)
    }

    @Test
    fun `typed amounts and percents reach the split in minor units and basis points`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400))))
        var state = fixture.presenter.reduce(fixture.presenter.load(), SplitUiEvent.ModeSelected(SplitMode.Amount))
        state = fixture.presenter.reduce(state, SplitUiEvent.AmountChanged("ana", "40.5"))
        assertEquals(ExpenseSplitMethod.Amounts(mapOf(ana.id to MoneyMinor(4_050))), fixture.build.last.method)

        state = fixture.presenter.reduce(state, SplitUiEvent.ModeSelected(SplitMode.Percent))
        fixture.presenter.reduce(state, SplitUiEvent.PercentChanged("ben", "12.5"))
        assertEquals(ExpenseSplitMethod.Percentages(mapOf(ben.id to PercentageBasisPoints(1_250))), fixture.build.last.method)
    }

    @Test
    fun `item sheet toggles who shares a line`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("pasta", 2_200), line("steak", 2_800))))
        var state = fixture.presenter.load()

        state = fixture.presenter.reduce(state, SplitUiEvent.ItemAssigneeToggled("steak", "ana"))
        state = fixture.presenter.reduce(state, SplitUiEvent.ItemAssigneeToggled("steak", "ben"))
        state = fixture.presenter.reduce(state, SplitUiEvent.ItemAssigneeToggled("steak", "ana"))

        assertEquals(setOf("ben"), state.lineInput("steak").shared)
        assertEquals(
            ExpenseSplitMethod.Items(mapOf(ReceiptItemId("steak") to ItemSplit.Shared(setOf(ben.id)))),
            fixture.build.last.method,
        )
    }

    @Test
    fun `a line can be split by units, amounts or percents`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("lemonade", 1_000, quantity = 2), line("wine", 3_000))))
        var state = fixture.presenter.load()

        state = fixture.presenter.reduce(state, SplitUiEvent.LineModeSelected("lemonade", LineMode.Units))
        state = fixture.presenter.reduce(state, SplitUiEvent.LineUnitsChanged("lemonade", "ana", "3"))
        assertEquals(emptyMap<String, String>(), state.lineInput("lemonade").units)
        state = fixture.presenter.reduce(state, SplitUiEvent.LineUnitsChanged("lemonade", "ana", "2"))
        state = fixture.presenter.reduce(state, SplitUiEvent.LineModeSelected("wine", LineMode.Percent))
        fixture.presenter.reduce(state, SplitUiEvent.LinePercentChanged("wine", "ben", "100"))

        assertEquals(
            ExpenseSplitMethod.Items(
                mapOf(
                    ReceiptItemId("lemonade") to ItemSplit.Units(mapOf(ana.id to 2)),
                    ReceiptItemId("wine") to ItemSplit.Percentages(mapOf(ben.id to PercentageBasisPoints(10_000))),
                ),
            ),
            fixture.build.last.method,
        )
    }

    @Test
    fun `custom fee amounts reach the split, discounts as credits`() = runBlocking {
        val fixture = Fixture(
            draft(lines = listOf(line("pasta", 2_000)), fees = listOf(fee("tip", FeeType.Tip, 500), fee("promo", FeeType.Discount, -200))),
        )
        var state = fixture.presenter.reduce(fixture.presenter.load(), SplitUiEvent.FeeModeSelected(FeeSplitMode.Custom))
        state = fixture.presenter.reduce(state, SplitUiEvent.FeeAmountChanged("tip", "ana", "5"))
        fixture.presenter.reduce(state, SplitUiEvent.FeeAmountChanged("promo", "ben", "2"))

        assertEquals(FeeSplitMode.Custom, fixture.build.last.feeMode)
        assertEquals(
            mapOf(FeeId("tip") to mapOf(ana.id to MoneyMinor(500)), FeeId("promo") to mapOf(ben.id to MoneyMinor(-200))),
            fixture.build.last.customFees,
        )
    }

    @Test
    fun `a saved custom split opens as it was`() = runBlocking {
        val assignment = ItemAssignment(
            ReceiptItemId("total"),
            ItemAssignmentMode.CustomAmount,
            listOf(ItemParticipantShare(ana.id, MoneyMinor(6_000)), ItemParticipantShare(ben.id, MoneyMinor(2_400))),
        )
        val state = Fixture(draft(lines = listOf(line("total", 8_400)), assignments = listOf(assignment))).presenter.load()

        assertEquals(SplitMode.Amount, state.mode)
        assertEquals(mapOf("ana" to "60.00", "ben" to "24.00"), state.amountInputs)
    }

    @Test
    fun `a total-only draft from Describe it becomes one priced line`() = runBlocking {
        val state = Fixture(totalOnlyDraft()).presenter.load()

        assertEquals(listOf(SplitLine("total", "Dinner: pizza, beer", 1, 7_500)), state.lines)
        assertEquals(ExpensePricingMode.Itemized, state.receipt?.pricingMode)
        assertEquals(8_000L, state.totalMinor)
    }

    @Test
    fun `an everyone-equal split of a total-only draft saves as total-only`() = runBlocking {
        val fixture = Fixture(totalOnlyDraft())
        fixture.build.totals = mapOf(ana.id to 3_750, ben.id to 3_750)

        fixture.presenter.writeDraft(fixture.presenter.load())

        val saved = requireNotNull(fixture.drafts.draft)
        assertEquals(ExpensePricingMode.TotalOnly, saved.receipt.pricingMode)
        assertEquals(listOf("pizza", "beer"), saved.receipt.descriptiveItems.map { it.name })
        assertEquals(ExpenseBaseAllocationMode.Equal, saved.baseAllocation?.mode)
        assertTrue(saved.itemAssignments.isEmpty())
    }

    @Test
    fun `any other split of a total-only draft saves the priced line`() = runBlocking {
        val fixture = Fixture(totalOnlyDraft())
        fixture.build.totals = mapOf(ana.id to 7_500)
        val state = fixture.presenter.reduce(fixture.presenter.load(), SplitUiEvent.IncludedToggled("ben"))

        fixture.presenter.writeDraft(state)

        val saved = requireNotNull(fixture.drafts.draft)
        assertEquals(ExpensePricingMode.Itemized, saved.receipt.pricingMode)
        assertNull(saved.baseAllocation)
        assertEquals(1, saved.itemAssignments.size)
    }

    @Test
    fun `removing a person clears their inputs`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400))))
        var state = fixture.presenter.reduce(fixture.presenter.load(), SplitUiEvent.AmountChanged("cleo", "10"))

        state = fixture.presenter.reduce(state, SplitUiEvent.People(ChoosePeopleUiEvent.RemoveParticipantClick("cleo")))

        assertEquals(emptyMap<String, String>(), state.amountInputs)
        assertEquals(listOf("ana", "ben"), state.people.participants.map { it.id })
    }

    @Test
    fun `save is blocked with the reason from the split`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400))))
        val state = fixture.presenter.load()

        fixture.build.errors = setOf(ExpenseSplitError.AmountsDoNotMatchTotal)
        assertEquals(SaveBlocker.AmountsLeft, fixture.presenter.saveBlocker(fixture.presenter.recompute(state)))

        fixture.build.errors = setOf(ExpenseSplitError.UnassignedItems)
        assertEquals(SaveBlocker.ItemsLeft, fixture.presenter.saveBlocker(fixture.presenter.recompute(state)))

        fixture.build.errors = emptySet()
        fixture.build.totals = mapOf(ana.id to 8_400)
        assertEquals(SaveBlocker.NeedsAnotherPerson, fixture.presenter.saveBlocker(fixture.presenter.recompute(state)))
    }

    @Test
    fun `saving keeps the payer and people with a share, and remembers guest names`() = runBlocking {
        val fixture = Fixture(draft(lines = listOf(line("total", 8_400)), payer = cleo))
        fixture.build.totals = mapOf(ana.id to 4_200, ben.id to 4_200)
        val state = fixture.presenter.load()

        assertNull(fixture.presenter.saveBlocker(state))
        assertTrue(fixture.presenter.writeDraft(state))

        val saved = requireNotNull(fixture.drafts.draft)
        assertEquals(listOf(ana.id, ben.id, cleo.id), saved.participants.map { it.id })
        assertEquals(cleo.id, saved.payerId)
        assertEquals(listOf("Ana", "Ben", "Cleo"), fixture.savedNames.added)

        fixture.build.totals = mapOf(ana.id to 8_400, ben.id to 0)
        val payerAna = fixture.presenter.recompute(state.copy(people = state.people.copy(payerId = "ben")))
        fixture.presenter.writeDraft(payerAna)
        assertEquals(listOf(ana.id, ben.id), requireNotNull(fixture.drafts.draft).participants.map { it.id })
    }

    private inner class Fixture(draft: ExpenseDraft) {
        val drafts = FakeDrafts(draft)
        val savedNames = FakeSavedNames()
        val build = RecordingBuild()
        val presenter = SplitPresenter(
            draftRepository = drafts,
            peoplePresenter = ChoosePeoplePresenter(drafts, savedNames, AlwaysValidPeople),
            buildSplit = build,
            savedParticipantRepository = savedNames,
        )
    }

    private fun draft(
        lines: List<ReceiptItem>,
        assignments: List<ItemAssignment> = emptyList(),
        payer: Participant = ana,
        fees: List<ReceiptFee> = emptyList(),
    ): ExpenseDraft = ExpenseDraft(
        id = ExpenseDraftId("draft"),
        receipt = Receipt(
            merchantName = "Dinner",
            currencyCode = CurrencyCode("USD"),
            items = lines,
            fees = fees,
            total = MoneyMinor(lines.sumOf { it.totalPrice.value } + fees.sumOf { it.amount.value }),
        ),
        participants = listOf(ana, ben, cleo),
        payerId = payer.id,
        itemAssignments = assignments,
        feeAllocations = emptyList(),
    )

    private fun totalOnlyDraft(): ExpenseDraft = ExpenseDraft(
        id = ExpenseDraftId("ai"),
        receipt = Receipt(
            merchantName = "Dinner",
            currencyCode = CurrencyCode("USD"),
            items = emptyList(),
            fees = listOf(fee("tip", FeeType.Tip, 500)),
            total = MoneyMinor(8_000),
            pricingMode = ExpensePricingMode.TotalOnly,
            descriptiveItems = listOf(
                DescriptiveExpenseItem(ReceiptItemId("d1"), "pizza"),
                DescriptiveExpenseItem(ReceiptItemId("d2"), "beer"),
            ),
        ),
        participants = listOf(ana, ben),
        payerId = ana.id,
        itemAssignments = emptyList(),
        feeAllocations = emptyList(),
    )

    private fun line(id: String, price: Long, quantity: Int = 1) =
        ReceiptItem(ReceiptItemId(id), id, Quantity(quantity), MoneyMinor(price / quantity), MoneyMinor(price))

    private fun fee(id: String, type: FeeType, amount: Long) = ReceiptFee(FeeId(id), type, id, MoneyMinor(amount))

    /** Records requests; returns the totals and errors a test sets (1 cent each until set). */
    private class RecordingBuild : BuildExpenseSplitUseCase {
        lateinit var last: ExpenseSplitRequest
        var errors: Set<ExpenseSplitError> = emptySet()
        var totals: Map<ParticipantId, Long> = emptyMap()

        override fun build(request: ExpenseSplitRequest): ExpenseSplitResult {
            last = request
            val amounts = request.participants.associate { it.id to (totals[it.id] ?: if (totals.isEmpty()) 1L else 0L) }
            return ExpenseSplitResult(
                itemAssignments = request.receipt.items.map { item ->
                    ItemAssignment(
                        item.id,
                        ItemAssignmentMode.SharedEqual,
                        amounts.filterValues { it > 0 }.map { (id, amount) -> ItemParticipantShare(id, MoneyMinor(amount)) },
                    )
                },
                feeAllocations = emptyList(),
                totals = request.participants.map { ParticipantSplitTotal(it.id, MoneyMinor(totals[it.id] ?: if (totals.isEmpty()) 1 else 0)) },
                leftToAssign = MoneyMinor.Zero,
                leftBasisPoints = null,
                unassignedItemIds = emptySet(),
                errors = errors,
            )
        }
    }

    private class FakeDrafts(var draft: ExpenseDraft?) : ExpenseDraftRepository {
        override suspend fun getDraft(): ExpenseDraft? = draft
        override suspend fun saveDraft(draft: ExpenseDraft) {
            this.draft = draft
        }
        override suspend fun clearDraft() {
            draft = null
        }
    }

    private class FakeSavedNames : SavedParticipantRepository {
        val added = mutableListOf<String>()
        override suspend fun getSavedParticipantNames(): List<SavedParticipantName> = emptyList()
        override suspend fun addSavedParticipantName(name: SavedParticipantName) {
            added += name.value
        }
        override suspend fun deleteSavedParticipantName(name: SavedParticipantName) = Unit
    }

    private object AlwaysValidPeople : ValidateParticipantsUseCase {
        override fun validate(participants: List<Participant>, payerId: ParticipantId) = ParticipantValidationResult.Valid
    }
}
