package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.AllocateFeesUseCase
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.ExpenseSplitError
import com.dps.setry.domain.expense.api.ExpenseSplitMethod
import com.dps.setry.domain.expense.api.ExpenseSplitRequest
import com.dps.setry.domain.expense.api.ExpenseSplitResult
import com.dps.setry.domain.expense.api.FeeAllocation
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ParticipantSplitTotal
import com.dps.setry.domain.expense.api.SplitTotalUseCase
import com.dps.setry.domain.expense.api.TotalSplitError
import com.dps.setry.domain.expense.api.TotalSplitMethod
import com.dps.setry.domain.expense.api.TotalSplitRequest
import com.dps.setry.domain.expense.api.TotalSplitResult
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId

class DefaultBuildExpenseSplitUseCase(
    private val splitTotal: SplitTotalUseCase = DefaultSplitTotalUseCase(),
    private val allocateFees: AllocateFeesUseCase = DefaultAllocateFeesUseCase(),
) : BuildExpenseSplitUseCase {
    override fun build(request: ExpenseSplitRequest): ExpenseSplitResult {
        val items = request.receipt.items
        val knownIds = request.participants.map { it.id }.toSet()
        val errors = mutableSetOf<ExpenseSplitError>()
        if (items.isEmpty()) errors += ExpenseSplitError.NoPricedItems

        var leftBasisPoints: Int? = null
        val unassigned = mutableSetOf<ReceiptItemId>()
        val assignments: List<ItemAssignment> = when (val method = request.method) {
            is ExpenseSplitMethod.Equal -> {
                if (method.participantIds.any { it !in knownIds }) errors += ExpenseSplitError.UnknownParticipant
                val included = request.participants.filter { it.id in method.participantIds }
                if (included.isEmpty()) {
                    errors += ExpenseSplitError.NobodyIncluded
                    emptyList()
                } else {
                    items.mapNotNull { item -> equalAssignment(item, included.map { it.id }.toSet(), request, errors) }
                }
            }
            is ExpenseSplitMethod.Items -> {
                if (method.assignees.values.flatten().any { it !in knownIds }) errors += ExpenseSplitError.UnknownParticipant
                items.mapNotNull { item ->
                    val people = method.assignees[item.id].orEmpty().filterTo(mutableSetOf()) { it in knownIds }
                    if (people.isEmpty()) {
                        unassigned += item.id
                        null
                    } else {
                        equalAssignment(item, people, request, errors)
                    }
                }.also { if (unassigned.isNotEmpty()) errors += ExpenseSplitError.UnassignedItems }
            }
            is ExpenseSplitMethod.Amounts,
            is ExpenseSplitMethod.Percentages,
            -> {
                val item = items.singleOrNull()
                if (item == null) {
                    if (items.isNotEmpty()) errors += ExpenseSplitError.NeedsSingleLine
                    emptyList()
                } else {
                    val totalMethod = when (method) {
                        is ExpenseSplitMethod.Amounts -> TotalSplitMethod.Amounts(method.amounts)
                        is ExpenseSplitMethod.Percentages -> TotalSplitMethod.Percentages(method.percentages)
                        else -> error("unreachable")
                    }
                    val result = split(item, request.participants.map { it.id }.toSet(), totalMethod, request)
                    if (method is ExpenseSplitMethod.Percentages) leftBasisPoints = result.leftBasisPoints
                    errors += result.errors.map(::toSplitError)
                    // Show live shares while typing; they only reach the draft once valid.
                    listOf(ItemAssignment(item.id, result.itemMode, result.shares))
                }
            }
        }

        val itemsTotal = items.sumOf { it.totalPrice.value }
        val assigned = assignments.sumOf { assignment -> assignment.shares.sumOf { it.amount.value } }
        val itemsValid = errors.isEmpty()
        val feeAllocations = if (itemsValid) allocateAllFees(request, assignments) else emptyList()

        val totals = request.participants.map { participant ->
            val itemShare = assignments.sumOf { assignment ->
                assignment.shares.filter { it.participantId == participant.id }.sumOf { it.amount.value }
            }
            val feeShare = feeAllocations.sumOf { allocation ->
                allocation.shares.filter { it.participantId == participant.id }.sumOf { it.amount.value }
            }
            ParticipantSplitTotal(participant.id, MoneyMinor(itemShare + feeShare))
        }

        return ExpenseSplitResult(
            itemAssignments = if (itemsValid) assignments.map { it.withoutEmptyShares() } else assignments,
            feeAllocations = feeAllocations,
            totals = totals,
            leftToAssign = MoneyMinor(itemsTotal - assigned),
            leftBasisPoints = leftBasisPoints,
            unassignedItemIds = unassigned,
            errors = errors,
        )
    }

    private fun equalAssignment(
        item: ReceiptItem,
        people: Set<ParticipantId>,
        request: ExpenseSplitRequest,
        errors: MutableSet<ExpenseSplitError>,
    ): ItemAssignment {
        val result = split(item, people, TotalSplitMethod.Equal, request)
        errors += result.errors.map(::toSplitError)
        return ItemAssignment(item.id, result.itemMode, result.shares)
    }

    private fun split(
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
    ): List<FeeAllocation> {
        val sharing = request.participants.filter { participant ->
            assignments.any { assignment -> assignment.shares.any { it.participantId == participant.id && it.amount.value > 0 } }
        }
        if (sharing.isEmpty()) return emptyList()
        return request.receipt.fees.map { fee ->
            when (request.feeMode) {
                FeeSplitMode.ByItems -> allocateFees.allocateProportional(fee, sharing, assignments, request.payerId)
                FeeSplitMode.Equal -> allocateFees.allocateEqual(fee, sharing, request.payerId)
            }
        }
    }

    /** Keeps the saved assignment free of people who take no part, as [TotalSplitResult.toItemAssignment] does. */
    private fun ItemAssignment.withoutEmptyShares(): ItemAssignment = copy(
        shares = shares.filter { share ->
            if (mode == ItemAssignmentMode.Percentage) {
                (share.percentage?.value ?: 0) > 0
            } else {
                share.amount.value > 0
            }
        },
    )

    private fun toSplitError(error: TotalSplitError): ExpenseSplitError = when (error) {
        TotalSplitError.TotalNotPositive -> ExpenseSplitError.NoPricedItems
        TotalSplitError.NoParticipants -> ExpenseSplitError.NobodyIncluded
        TotalSplitError.UnknownParticipant -> ExpenseSplitError.UnknownParticipant
        TotalSplitError.NegativeAmount -> ExpenseSplitError.NegativeAmount
        TotalSplitError.AmountsDoNotMatchTotal -> ExpenseSplitError.AmountsDoNotMatchTotal
        TotalSplitError.PercentagesDoNotAddUp -> ExpenseSplitError.PercentagesDoNotAddUp
    }
}
