package com.dps.setry.domain.expense.impl

import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.expense.api.PercentageBasisPoints
import com.dps.setry.domain.expense.api.SplitTotalUseCase
import com.dps.setry.domain.expense.api.TotalSplitError
import com.dps.setry.domain.expense.api.TotalSplitMethod
import com.dps.setry.domain.expense.api.TotalSplitRequest
import com.dps.setry.domain.expense.api.TotalSplitResult
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.receipt.api.MoneyMinor

class DefaultSplitTotalUseCase : SplitTotalUseCase {
    override fun split(request: TotalSplitRequest): TotalSplitResult {
        val baseErrors = buildSet {
            if (request.total.value <= 0) add(TotalSplitError.TotalNotPositive)
            if (request.participants.isEmpty()) add(TotalSplitError.NoParticipants)
        }
        return when (val method = request.method) {
            TotalSplitMethod.Equal -> splitEqually(request, baseErrors)
            is TotalSplitMethod.Amounts -> splitByAmounts(request, method, baseErrors)
            is TotalSplitMethod.Percentages -> splitByPercentages(request, method, baseErrors)
        }
    }

    private fun splitEqually(
        request: TotalSplitRequest,
        baseErrors: Set<TotalSplitError>,
    ): TotalSplitResult {
        val amounts = if (request.participants.isEmpty()) {
            emptyMap()
        } else {
            DeterministicSplitRounding.splitEvenly(
                total = MoneyMinor(request.total.value.coerceAtLeast(0)),
                orderedRecipients = request.participants.inRemainderOrder(request.payerId).map { it.id },
            )
        }
        val shares = request.participants.map { participant ->
            ItemParticipantShare(participant.id, amounts.getValue(participant.id))
        }
        // A tiny total can leave some people at zero; one person left is a full assignment.
        val mode = if (shares.count { it.amount.value > 0 } <= 1) {
            ItemAssignmentMode.Full
        } else {
            ItemAssignmentMode.SharedEqual
        }
        return result(request, mode, shares, leftBasisPoints = null, errors = baseErrors)
    }

    private fun splitByAmounts(
        request: TotalSplitRequest,
        method: TotalSplitMethod.Amounts,
        baseErrors: Set<TotalSplitError>,
    ): TotalSplitResult {
        val shares = request.participants.map { participant ->
            ItemParticipantShare(participant.id, method.amounts[participant.id] ?: MoneyMinor.Zero)
        }
        val errors = buildSet {
            addAll(baseErrors)
            if (method.amounts.keys.any { it !in request.participantIds() }) {
                add(TotalSplitError.UnknownParticipant)
            }
            if (shares.any { it.amount.value < 0 }) add(TotalSplitError.NegativeAmount)
            if (shares.sumOf { it.amount.value } != request.total.value) {
                add(TotalSplitError.AmountsDoNotMatchTotal)
            }
        }
        return result(request, ItemAssignmentMode.CustomAmount, shares, leftBasisPoints = null, errors = errors)
    }

    private fun splitByPercentages(
        request: TotalSplitRequest,
        method: TotalSplitMethod.Percentages,
        baseErrors: Set<TotalSplitError>,
    ): TotalSplitResult {
        val basisPoints = request.participants.associate { participant ->
            participant.id to (method.percentages[participant.id]?.value ?: 0)
        }
        val assignedBasisPoints = basisPoints.values.sum()
        val total = request.total.value.coerceAtLeast(0)
        val amounts = basisPoints.mapValues { (_, points) ->
            (total * points) / PercentageBasisPoints.MAX_BASIS_POINTS
        }.toMutableMap()

        // Only a complete 100% has rounding remainder to hand out: payer first, then creation order.
        if (assignedBasisPoints == PercentageBasisPoints.MAX_BASIS_POINTS) {
            var remainder = total - amounts.values.sum()
            request.participants.inRemainderOrder(request.payerId)
                .filter { basisPoints.getValue(it.id) > 0 }
                .forEach { participant ->
                    if (remainder > 0) {
                        amounts[participant.id] = amounts.getValue(participant.id) + 1
                        remainder -= 1
                    }
                }
        }

        val shares = request.participants.map { participant ->
            ItemParticipantShare(
                participantId = participant.id,
                amount = MoneyMinor(amounts.getValue(participant.id)),
                percentage = PercentageBasisPoints(basisPoints.getValue(participant.id)),
            )
        }
        val errors = buildSet {
            addAll(baseErrors)
            if (method.percentages.keys.any { it !in request.participantIds() }) {
                add(TotalSplitError.UnknownParticipant)
            }
            if (assignedBasisPoints != PercentageBasisPoints.MAX_BASIS_POINTS) {
                add(TotalSplitError.PercentagesDoNotAddUp)
            }
        }
        return result(
            request = request,
            mode = ItemAssignmentMode.Percentage,
            shares = shares,
            leftBasisPoints = PercentageBasisPoints.MAX_BASIS_POINTS - assignedBasisPoints,
            errors = errors,
        )
    }

    private fun result(
        request: TotalSplitRequest,
        mode: ItemAssignmentMode,
        shares: List<ItemParticipantShare>,
        leftBasisPoints: Int?,
        errors: Set<TotalSplitError>,
    ) = TotalSplitResult(
        itemMode = mode,
        shares = shares,
        leftToAssign = MoneyMinor(request.total.value - shares.sumOf { it.amount.value }),
        leftBasisPoints = leftBasisPoints,
        errors = errors,
    )

    private fun TotalSplitRequest.participantIds(): Set<ParticipantId> = participants.map { it.id }.toSet()

    private fun List<Participant>.inRemainderOrder(payerId: ParticipantId): List<Participant> =
        sortedBy { if (it.id == payerId) -1 else it.creationOrder }
}
