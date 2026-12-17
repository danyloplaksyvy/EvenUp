package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.AllocateFeesUseCase
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.ExpenseSplitResult
import com.dps.setry.domain.expense.api.FeeAllocation
import com.dps.setry.domain.expense.api.FeeAllocationMode
import com.dps.setry.domain.expense.api.FeeParticipantShare
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.expense.api.ItemSplit
import com.dps.setry.domain.expense.api.ParticipantSplitTotal
import com.dps.setry.domain.expense.api.SplitTotalUseCase
import com.dps.setry.domain.expense.api.TotalSplitError
import com.dps.setry.domain.expense.api.TotalSplitMethod
import com.dps.setry.domain.expense.api.TotalSplitRequest
import com.dps.setry.domain.expense.api.TotalSplitResult
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId

class DefaultBuildExpenseSplitUseCase(
    private val splitTotal: SplitTotalUseCase = DefaultSplitTotalUseCase(),
    private val allocateFees: AllocateFeesUseCase = DefaultAllocateFeesUseCase(),
) : BuildExpenseSplitUseCase {
    override fun build(request: ExpenseSplitRequest): ExpenseSplitResult {
        if (request.receipt.items.isEmpty()) return emptyResult(request, setOf(ExpenseSplitError.NoPricedItems))
        val method = request.method
        val typedTotal = request.receipt.items.size == 1 && request.receipt.fees.isEmpty()
        return if (!typedTotal && (method is ExpenseSplitMethod.Amounts || method is ExpenseSplitMethod.Percentages)) {
            buildWholeBill(request, method)
        } else {
            buildByLines(request, method)
        }
    }

    /** Equal, Items, and Amounts/Percentages on a typed total: lines first, then fees. */
    private fun buildByLines(request: ExpenseSplitRequest, method: ExpenseSplitMethod): ExpenseSplitResult {
        val items = request.receipt.items
        val knownIds = request.participants.map { it.id }.toSet()
        val errors = mutableSetOf<ExpenseSplitError>()
        val unassigned = mutableSetOf<ReceiptItemId>()
        val incomplete = mutableSetOf<ReceiptItemId>()
        var leftBasisPoints: Int? = null

        val assignments: List<ItemAssignment> = when (method) {
            is ExpenseSplitMethod.Equal -> {
                if (method.participantIds.any { it !in knownIds }) errors += ExpenseSplitError.UnknownParticipant
                val included = method.participantIds.filterTo(mutableSetOf()) { it in knownIds }
                if (included.isEmpty()) {
                    errors += ExpenseSplitError.NobodyIncluded
                    emptyList()
                } else {
                    items.map { item -> totalSplit(item, included, TotalSplitMethod.Equal, request).toAssignment(item.id) }
                }
            }
            is ExpenseSplitMethod.Items -> items.mapNotNull { item ->
                val split = method.lines[item.id]
                if (split != null && split.people().any { it !in knownIds }) errors += ExpenseSplitError.UnknownParticipant
                val line = split?.let { lineSplit(item, it, knownIds, request) }
                when {
                    line == null -> {
                        unassigned += item.id
                        null
                    }
                    !line.complete -> {
                        incomplete += item.id
                        if (line.negative) errors += ExpenseSplitError.NegativeAmount
                        line.assignment
                    }
                    else -> line.assignment
                }
            }
            is ExpenseSplitMethod.Amounts,
            is ExpenseSplitMethod.Percentages,
            -> {
                val item = items.single()
                val totalMethod = if (method is ExpenseSplitMethod.Amounts) {
                    TotalSplitMethod.Amounts(method.amounts)
                } else {
                    TotalSplitMethod.Percentages((method as ExpenseSplitMethod.Percentages).percentages)
                }
                val result = totalSplit(item, knownIds, totalMethod, request)
                if (method is ExpenseSplitMethod.Percentages) leftBasisPoints = result.leftBasisPoints
                errors += result.errors.map(::toSplitError)
                listOf(result.toAssignment(item.id))
            }
        }
        if (unassigned.isNotEmpty()) errors += ExpenseSplitError.UnassignedItems
        if (incomplete.isNotEmpty()) errors += ExpenseSplitError.ItemSplitsDoNotAddUp

        val itemsValid = errors.isEmpty()
        val incompleteFees = mutableSetOf<FeeId>()
        val feeAllocations = if (itemsValid) allocateAllFees(request, assignments, incompleteFees) else emptyList()
        if (incompleteFees.isNotEmpty()) errors += ExpenseSplitError.FeesDoNotAddUp

        val itemsTotal = items.sumOf { it.totalPrice.value }
        val assigned = assignments.sumOf { assignment -> assignment.shares.sumOf { it.amount.value } }
        return ExpenseSplitResult(
            itemAssignments = if (itemsValid) assignments.map { it.withoutEmptyShares() } else assignments,
            feeAllocations = feeAllocations,
            totals = totals(request, assignments, feeAllocations),
            leftToAssign = MoneyMinor(itemsTotal - assigned),
            leftBasisPoints = leftBasisPoints,
            unassignedItemIds = unassigned,
            incompleteItemIds = incomplete,
            incompleteFeeIds = incompleteFees,
            errors = errors,
        )
    }

    /** Amounts or Percentages of a receipt: each person pays exactly their share of the total. */
    private fun buildWholeBill(request: ExpenseSplitRequest, method: ExpenseSplitMethod): ExpenseSplitResult {
        val total = request.receipt.total
        val knownIds = request.participants.map { it.id }.toSet()
        val errors = mutableSetOf<ExpenseSplitError>()
        if (total.value <= 0) return emptyResult(request, setOf(ExpenseSplitError.NoPricedItems))

        val totalMethod = when (method) {
            is ExpenseSplitMethod.Amounts -> TotalSplitMethod.Amounts(method.amounts)
            is ExpenseSplitMethod.Percentages -> TotalSplitMethod.Percentages(method.percentages)
            else -> error("Only Amounts and Percentages cover the whole bill.")
        }
        val split = splitTotal.split(
            TotalSplitRequest(total, request.participants.filter { it.id in knownIds }, request.payerId, totalMethod),
        )
        errors += split.errors.map(::toSplitError)
        val targets = split.shares.associate { it.participantId to it.amount.value }

        val (assignments, fees) = if (errors.isEmpty()) fillLines(request, targets) else emptyList<ItemAssignment>() to emptyList()
        val totals = if (errors.isEmpty()) {
            totals(request, assignments, fees)
        } else {
            request.participants.map { ParticipantSplitTotal(it.id, MoneyMinor(targets[it.id] ?: 0)) }
        }
        return ExpenseSplitResult(
            itemAssignments = assignments,
            feeAllocations = fees,
            totals = totals,
            leftToAssign = split.leftToAssign,
            leftBasisPoints = split.leftBasisPoints,
            unassignedItemIds = emptySet(),
            errors = errors,
        )
    }

    /**
     * Gives each person exactly [targets]. Discounts are shared in proportion to the targets
     * (which raises what each person covers of the other lines), then items and positive fees
     * are filled in receipt order, person by person in screen order.
     */
    private fun fillLines(
        request: ExpenseSplitRequest,
        targets: Map<ParticipantId, Long>,
    ): Pair<List<ItemAssignment>, List<FeeAllocation>> {
        val people = request.participants.filter { (targets[it.id] ?: 0) > 0 }
        val remaining = people.associate { it.id to (targets[it.id] ?: 0) }.toMutableMap()
        val ordered = people.inRemainderOrder(request.payerId).map { it.id }

        val discountAllocations = request.receipt.fees.filter { it.amount.value < 0 }.map { fee ->
            val shares = WeightedSplit.allocate(-fee.amount.value, ordered, targets)
            shares.forEach { (id, amount) -> remaining[id] = remaining.getValue(id) + amount }
            fee.id to FeeAllocation(
                feeId = fee.id,
                mode = FeeAllocationMode.Custom,
                shares = shares.filterValues { it > 0 }.map { (id, amount) -> FeeParticipantShare(id, MoneyMinor(-amount)) },
            )
        }.toMap()

        var cursor = 0
        fun take(amount: Long): List<Pair<ParticipantId, Long>> {
            var need = amount
            val taken = mutableListOf<Pair<ParticipantId, Long>>()
            while (need > 0 && cursor < people.size) {
                val id = people[cursor].id
                val piece = minOf(need, remaining.getValue(id))
                if (piece > 0) {
                    taken += id to piece
                    remaining[id] = remaining.getValue(id) - piece
                    need -= piece
                }
                if (remaining.getValue(id) == 0L) cursor++
            }
            // A free line still needs someone on it.
            if (taken.isEmpty()) taken += (people.getOrNull(cursor) ?: people.last()).id to 0L
            return taken
        }

        val assignments = request.receipt.items.map { item ->
            val taken = take(item.totalPrice.value)
            ItemAssignment(
                receiptItemId = item.id,
                mode = if (taken.size == 1) ItemAssignmentMode.Full else ItemAssignmentMode.CustomAmount,
                shares = taken.map { (id, amount) -> ItemParticipantShare(id, MoneyMinor(amount)) },
            )
        }
        val fees = request.receipt.fees.map { fee ->
            discountAllocations[fee.id] ?: FeeAllocation(
                feeId = fee.id,
                mode = FeeAllocationMode.Custom,
                shares = take(fee.amount.value).map { (id, amount) -> FeeParticipantShare(id, MoneyMinor(amount)) },
            )
        }
        return assignments to fees
    }

    private class LineSplit(val assignment: ItemAssignment, val complete: Boolean, val negative: Boolean = false)

    /** Null when nobody is on the line yet. */
    private fun lineSplit(
        item: ReceiptItem,
        split: ItemSplit,
        knownIds: Set<ParticipantId>,
        request: ExpenseSplitRequest,
    ): LineSplit? = when (split) {
        is ItemSplit.Shared -> {
            val people = split.participantIds.filterTo(mutableSetOf()) { it in knownIds }
            if (people.isEmpty()) null else LineSplit(totalSplit(item, people, TotalSplitMethod.Equal, request).toAssignment(item.id), true)
        }
        is ItemSplit.Units -> {
            val units = split.units.filter { (id, count) -> id in knownIds && count > 0 }
            if (units.isEmpty()) {
                null
            } else {
                val ordered = request.participants.filter { it.id in units }.inRemainderOrder(request.payerId).map { it.id }
                val amounts = WeightedSplit.allocate(item.totalPrice.value, ordered, units.mapValues { it.value.toLong() })
                LineSplit(
                    assignment = ItemAssignment(
                        receiptItemId = item.id,
                        mode = ItemAssignmentMode.ByUnits,
                        shares = request.participants.filter { it.id in units }.map { participant ->
                            ItemParticipantShare(
                                participantId = participant.id,
                                amount = MoneyMinor(amounts.getValue(participant.id)),
                                quantity = Quantity(units.getValue(participant.id)),
                            )
                        },
                    ),
                    complete = units.values.sum() == item.quantity.value,
                )
            }
        }
        is ItemSplit.Amounts -> {
            if (split.amounts.none { (id, amount) -> id in knownIds && amount.value != 0L }) {
                null
            } else {
                val result = totalSplit(item, knownIds, TotalSplitMethod.Amounts(split.amounts.filterKeys { it in knownIds }), request)
                LineSplit(result.toAssignment(item.id), result.isValid, TotalSplitError.NegativeAmount in result.errors)
            }
        }
        is ItemSplit.Percentages -> {
            if (split.percentages.none { (id, points) -> id in knownIds && points.value > 0 }) {
                null
            } else {
                val result = totalSplit(item, knownIds, TotalSplitMethod.Percentages(split.percentages.filterKeys { it in knownIds }), request)
                LineSplit(result.toAssignment(item.id), result.isValid)
            }
        }
    }

    private fun totalSplit(
        item: ReceiptItem,
        people: Set<ParticipantId>,
        method: TotalSplitMethod,
        request: ExpenseSplitRequest,
    ): TotalSplitResult = splitTotal.split(
        TotalSplitRequest(
            total = item.totalPrice,
            participants = request.participants.filter { it.id in people },
            payerId = request.payerId,
            method = method,
        ),
    )

    private fun allocateAllFees(
        request: ExpenseSplitRequest,
        assignments: List<ItemAssignment>,
        incompleteFees: MutableSet<FeeId>,
    ): List<FeeAllocation> {
        val sharing = request.participants.filter { participant ->
            assignments.any { assignment -> assignment.shares.any { it.participantId == participant.id && it.amount.value > 0 } }
        }
        if (sharing.isEmpty()) return emptyList()
        return request.receipt.fees.map { fee ->
            when (request.feeMode) {
                FeeSplitMode.ByItems -> allocateFees.allocateProportional(fee, sharing, assignments, request.payerId)
                FeeSplitMode.Equal -> allocateFees.allocateEqual(fee, sharing, request.payerId)
                FeeSplitMode.Custom -> {
                    val shares = request.participants.mapNotNull { participant ->
                        request.customFees[fee.id]?.get(participant.id)
                            ?.takeIf { it.value != 0L }
                            ?.let { FeeParticipantShare(participant.id, it) }
                    }
                    if (!allocateFees.validateCustom(fee, request.participants, shares).isValid) incompleteFees += fee.id
                    FeeAllocation(fee.id, FeeAllocationMode.Custom, shares)
                }
            }
        }
    }

    private fun totals(
        request: ExpenseSplitRequest,
        assignments: List<ItemAssignment>,
        fees: List<FeeAllocation>,
    ): List<ParticipantSplitTotal> = request.participants.map { participant ->
        val itemShare = assignments.sumOf { assignment ->
            assignment.shares.filter { it.participantId == participant.id }.sumOf { it.amount.value }
        }
        val feeShare = fees.sumOf { allocation ->
            allocation.shares.filter { it.participantId == participant.id }.sumOf { it.amount.value }
        }
        ParticipantSplitTotal(participant.id, MoneyMinor(itemShare + feeShare))
    }

    private fun emptyResult(request: ExpenseSplitRequest, errors: Set<ExpenseSplitError>) = ExpenseSplitResult(
        itemAssignments = emptyList(),
        feeAllocations = emptyList(),
        totals = request.participants.map { ParticipantSplitTotal(it.id, MoneyMinor.Zero) },
        leftToAssign = request.receipt.total,
        leftBasisPoints = null,
        unassignedItemIds = emptySet(),
        errors = errors,
    )

    private fun TotalSplitResult.toAssignment(itemId: ReceiptItemId) = ItemAssignment(itemId, itemMode, shares)

    /** Keeps the saved assignment free of people who take no part, as [TotalSplitResult.toItemAssignment] does. */
    private fun ItemAssignment.withoutEmptyShares(): ItemAssignment = copy(
        shares = shares.filter { share ->
            when (mode) {
                ItemAssignmentMode.Percentage -> (share.percentage?.value ?: 0) > 0
                ItemAssignmentMode.ByUnits -> (share.quantity?.value ?: 0) > 0
                else -> share.amount.value > 0
            }
        },
    )

    private fun ItemSplit.people(): Set<ParticipantId> = when (this) {
        is ItemSplit.Shared -> participantIds
        is ItemSplit.Units -> units.keys
        is ItemSplit.Amounts -> amounts.keys
        is ItemSplit.Percentages -> percentages.keys
    }

    private fun List<Participant>.inRemainderOrder(payerId: ParticipantId): List<Participant> =
        sortedBy { if (it.id == payerId) -1 else it.creationOrder }

    private fun toSplitError(error: TotalSplitError): ExpenseSplitError = when (error) {
        TotalSplitError.TotalNotPositive -> ExpenseSplitError.NoPricedItems
        TotalSplitError.NoParticipants -> ExpenseSplitError.NobodyIncluded
        TotalSplitError.UnknownParticipant -> ExpenseSplitError.UnknownParticipant
        TotalSplitError.NegativeAmount -> ExpenseSplitError.NegativeAmount
        TotalSplitError.AmountsDoNotMatchTotal -> ExpenseSplitError.AmountsDoNotMatchTotal
        TotalSplitError.PercentagesDoNotAddUp -> ExpenseSplitError.PercentagesDoNotAddUp
    }
}

/** Splits [total] cents by [weights]: floors first, then one cent each in [ordered] order. */
internal object WeightedSplit {
    fun allocate(total: Long, ordered: List<ParticipantId>, weights: Map<ParticipantId, Long>): Map<ParticipantId, Long> {
        val positive = ordered.filter { (weights[it] ?: 0) > 0 }
        val weightTotal = positive.sumOf { weights.getValue(it) }
        if (weightTotal == 0L) return ordered.associateWith { 0L }
        val shares = positive.associateWith { (total * weights.getValue(it)) / weightTotal }.toMutableMap()
        var remainder = total - shares.values.sum()
        for (id in positive) {
            if (remainder <= 0) break
            shares[id] = shares.getValue(id) + 1
            remainder--
        }
        return ordered.associateWith { shares[it] ?: 0L }
    }
}
