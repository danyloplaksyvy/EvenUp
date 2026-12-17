package com.dps.setry.data.expense.impl

import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseDataException
import com.dps.setry.data.expense.api.ExpenseDataFailureReason
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expense.api.ExpenseSaveResult
import com.dps.setry.data.expense.api.ExpenseSaveTarget
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.sharing.api.SavedShareLink
import com.dps.setry.data.sharing.api.ShareLinkResponseMapper
import com.dps.setry.domain.expense.api.ExpenseSummary
import com.dps.setry.domain.expense.api.ExpenseBaseAllocation
import com.dps.setry.domain.expense.api.FeeAllocation
import com.dps.setry.domain.expense.api.FeeParticipantShare
import com.dps.setry.domain.expense.api.FinalizedExpensePayload
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.expense.api.ParticipantExpenseSummary
import com.dps.setry.domain.expense.api.SettlementRow
import com.dps.setry.domain.expense.api.ExpenseId
import com.dps.setry.domain.expense.api.SavedExpense
import com.dps.setry.domain.expense.api.SavedExpenseLine
import com.dps.setry.domain.expense.api.SavedExpenseDescription
import com.dps.setry.domain.expense.api.SavedExpenseParticipant
import com.dps.setry.domain.expense.api.SavedExpenseRole
import com.dps.setry.domain.expense.api.SavedExpenseShare
import com.dps.setry.domain.expense.api.SavedExpenseSnapshot
import com.dps.setry.domain.expense.api.SavedParticipantSummary
import com.dps.setry.domain.expense.api.SavedSettlement
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import java.util.UUID
import java.time.Instant
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.ExpensePricingMode
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptFee
import com.dps.setry.domain.receipt.api.ReceiptItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class WorkerExpenseRepository(
    private val workerApiClient: WorkerApiClient,
    private val shareLinkResponseMapper: ShareLinkResponseMapper,
    private val draftRepository: ExpenseDraftRepository? = null,
    private val aiSessionRepository: AiExpenseSessionRepository? = null,
    private val authenticatedWorkerApiClient: AuthenticatedWorkerApiClient? = null,
    private val v2Enabled: Boolean = false,
    private val idempotencyKeyFactory: () -> String = { "android-${UUID.randomUUID()}" },
    private val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    },
) : ExpenseRepository {
    override suspend fun getExpense(expenseId: String): SavedExpense {
        val authenticatedClient = authenticatedWorkerApiClient
        if (!v2Enabled || authenticatedClient == null) {
            throw ExpenseDataException("Authenticated expense reads are disabled.", ExpenseDataFailureReason.Rejected)
        }
        return when (val response = authenticatedClient.get("/v2/expenses/$expenseId")) {
            is WorkerApiResult.Failure -> throw ExpenseDataException(
                "Expense read request failed.",
                response.error.toExpenseFailureReason(),
            )
            is WorkerApiResult.Success -> runCatching {
                json.decodeFromString<SavedExpenseResponseDto>(response.response.body).toDomain()
            }.getOrElse { error ->
                throw ExpenseDataException("Expense read response was invalid.", cause = error)
            }
        }
    }

    override suspend fun saveFinalizedExpense(payload: FinalizedExpensePayload): SavedShareLink {
        return requireSaved(save(payload, ExpenseSaveTarget.AnonymousV1))
    }

    override suspend fun saveFinalizedExpense(
        payload: FinalizedExpensePayload,
        target: ExpenseSaveTarget,
    ): ExpenseSaveResult = save(payload, target)

    private suspend fun save(
        payload: FinalizedExpensePayload,
        target: ExpenseSaveTarget,
    ): ExpenseSaveResult {
        // Groups exist only for accounts: an anonymous share never carries one.
        val sent = if (target == ExpenseSaveTarget.AnonymousV1) payload.copy(groupId = null) else payload
        val requestBody = json.encodeToString(sent.toDto())
        val response = when (target) {
            ExpenseSaveTarget.AnonymousV1 -> workerApiClient.postJson("/v1/expenses", requestBody)
            ExpenseSaveTarget.AuthenticatedV2 -> {
                val authenticatedClient = authenticatedWorkerApiClient
                if (!v2Enabled || authenticatedClient == null) {
                    throw ExpenseDataException(
                        message = "Authenticated expense saves are disabled.",
                        reason = ExpenseDataFailureReason.Rejected,
                    )
                }
                authenticatedClient.sendJson(
                    method = "POST",
                    path = "/v2/expenses",
                    body = requestBody,
                    headers = mapOf("Idempotency-Key" to idempotencyKeyFactory()),
                )
            }
        }
        return when (response) {
            is WorkerApiResult.Failure -> response.error.invalidLinkedParticipants(json)
                ?: throw ExpenseDataException(
                    message = "Expense save request failed.",
                    reason = response.error.toExpenseFailureReason(),
                )
            is WorkerApiResult.Success -> ExpenseSaveResult.Saved(mapSaveResponse(response.response.body)).also {
                draftRepository?.clearDraft()
                aiSessionRepository?.clearSession()
            }
        }
    }

    private fun requireSaved(result: ExpenseSaveResult): SavedShareLink = when (result) {
        is ExpenseSaveResult.Saved -> result.share
        is ExpenseSaveResult.InvalidLinkedParticipants -> throw ExpenseDataException(
            message = "Anonymous expense save unexpectedly rejected linked participants.",
            reason = ExpenseDataFailureReason.Rejected,
        )
    }

    private fun mapSaveResponse(body: String): SavedShareLink {
        val dto = try {
            json.decodeFromString<SaveExpenseResponseDto>(body)
        } catch (error: SerializationException) {
            throw ExpenseDataException("Expense save response was invalid.", cause = error)
        }

        return try {
            shareLinkResponseMapper.map(
                expenseId = dto.expenseId,
                shareId = dto.shareId,
                shareUrl = dto.shareUrl,
            )
        } catch (error: IllegalArgumentException) {
            throw ExpenseDataException("Expense save response contained invalid values.", cause = error)
        }
    }
}

private fun WorkerNetworkError.toExpenseFailureReason(): ExpenseDataFailureReason = when (this) {
    WorkerNetworkError.ConnectionFailed,
    WorkerNetworkError.InvalidBaseUrl,
    WorkerNetworkError.InvalidPath,
    -> ExpenseDataFailureReason.Connection
    WorkerNetworkError.Timeout -> ExpenseDataFailureReason.Timeout
    is WorkerNetworkError.HttpFailure -> ExpenseDataFailureReason.Rejected
    WorkerNetworkError.Unknown -> ExpenseDataFailureReason.Unknown
}

private fun FinalizedExpensePayload.toDto(): SaveExpenseRequestDto = SaveExpenseRequestDto(
    schemaVersion = if (receipt.pricingMode == ExpensePricingMode.TotalOnly) 2 else 1,
    title = receipt.merchantName,
    receipt = receipt.toDto(),
    participants = participants.map { participant -> participant.toDto() },
    payerParticipantId = payerId.value,
    itemAssignments = itemAssignments.map { assignment -> assignment.toDto() },
    feeAllocations = feeAllocations.map { allocation -> allocation.toDto() },
    summary = summary.toDto(includeBaseShare = receipt.pricingMode == ExpensePricingMode.TotalOnly),
    guestAccess = guestPasscode?.let { passcode -> GuestAccessDto(passcode) },
    baseAllocation = baseAllocation?.toDto(),
    groupId = groupId,
)

private fun Receipt.toDto(): ReceiptDto = ReceiptDto(
    merchantName = merchantName,
    transactionDate = transactionDateLabel,
    currency = currencyCode.value,
    items = items.map { item -> item.toDto() },
    fees = fees.map { fee -> fee.toDto() },
    subtotalMinor = subtotal?.value,
    totalMinor = total.value,
    pricingMode = pricingMode.takeIf { it == ExpensePricingMode.TotalOnly }?.let { "TOTAL_ONLY" },
    descriptiveItems = descriptiveItems.takeIf { pricingMode == ExpensePricingMode.TotalOnly }?.map { item ->
        DescriptiveItemDto(item.id.value, item.name, item.quantity?.value)
    },
)

private fun ExpenseBaseAllocation.toDto(): BaseAllocationDto = BaseAllocationDto(
    mode = mode.name.uppercase(),
    shares = shares.map { share -> BaseParticipantShareDto(share.participantId.value, share.amount.value) },
)

private fun ReceiptItem.toDto(): ReceiptItemDto = ReceiptItemDto(
    id = id.value,
    name = name,
    quantity = quantity.value,
    unitPriceMinor = unitPrice.value,
    totalPriceMinor = totalPrice.value,
)

private fun ReceiptFee.toDto(): ReceiptFeeDto = ReceiptFeeDto(
    id = id.value,
    type = type.toWireType(),
    label = label,
    amountMinor = amount.value,
)

private fun Participant.toDto(): ParticipantDto = ParticipantDto(
    id = id.value,
    name = name,
    displayNameSnapshot = displayNameSnapshot,
    linkedUserId = linkedUserId?.value,
    source = source.name,
    creationOrder = creationOrder,
    isSavedLocalName = isSavedLocalName,
)

private fun ItemAssignment.toDto(): ItemAssignmentDto = ItemAssignmentDto(
    receiptItemId = receiptItemId.value,
    mode = mode.name,
    shares = shares.map { share -> share.toDto() },
)

private fun ItemParticipantShare.toDto(): ItemParticipantShareDto = ItemParticipantShareDto(
    participantId = participantId.value,
    amountMinor = amount.value,
    quantity = quantity?.value,
    percentageBasisPoints = percentage?.value,
)

private fun FeeAllocation.toDto(): FeeAllocationDto = FeeAllocationDto(
    feeId = feeId.value,
    mode = mode.name,
    shares = shares.map { share -> share.toDto() },
)

private fun FeeParticipantShare.toDto(): FeeParticipantShareDto = FeeParticipantShareDto(
    participantId = participantId.value,
    amountMinor = amount.value,
)

private fun ExpenseSummary.toDto(includeBaseShare: Boolean): ExpenseSummaryDto = ExpenseSummaryDto(
    receiptTotalMinor = receiptTotal.value,
    participantSummaries = participantSummaries.map { summary -> summary.toDto(includeBaseShare) },
    settlementRows = settlementRows.map { row -> row.toDto() },
)

private fun ParticipantExpenseSummary.toDto(includeBaseShare: Boolean): ParticipantExpenseSummaryDto = ParticipantExpenseSummaryDto(
    participantId = participantId.value,
    assignedItemTotalMinor = assignedItemTotal.value,
    allocatedFeeTotalMinor = allocatedFeeTotal.value,
    discountCreditTotalMinor = discountCreditTotal.value,
    shareMinor = personShare.value,
    paidMinor = amountPaid.value,
    netBalanceMinor = netBalance.value,
    baseShareMinor = baseShare.value.takeIf { includeBaseShare },
)

private fun FeeType.toWireType(): String = when (this) {
    FeeType.Tax -> "TAX"
    FeeType.Tip -> "TIP"
    FeeType.ServiceFee -> "SERVICE_FEE"
    FeeType.Discount -> "DISCOUNT"
    FeeType.Other -> "OTHER"
}

private fun SettlementRow.toDto(): SettlementRowDto = SettlementRowDto(
    fromParticipantId = fromParticipantId.value,
    toParticipantId = toParticipantId.value,
    amountMinor = amount.value,
)

@Serializable
private data class SaveExpenseRequestDto(
    val schemaVersion: Int,
    val title: String,
    val receipt: ReceiptDto,
    val participants: List<ParticipantDto>,
    val payerParticipantId: String,
    val itemAssignments: List<ItemAssignmentDto>,
    val feeAllocations: List<FeeAllocationDto>,
    val summary: ExpenseSummaryDto,
    val guestAccess: GuestAccessDto? = null,
    val baseAllocation: BaseAllocationDto? = null,
    val groupId: String? = null,
)

@Serializable
private data class GuestAccessDto(
    val passcode: String,
)

@Serializable
private data class ReceiptDto(
    val merchantName: String,
    val transactionDate: String?,
    val currency: String,
    val items: List<ReceiptItemDto>,
    val fees: List<ReceiptFeeDto>,
    val subtotalMinor: Long?,
    val totalMinor: Long,
    val pricingMode: String? = null,
    val descriptiveItems: List<DescriptiveItemDto>? = null,
)

@Serializable
private data class DescriptiveItemDto(
    val id: String,
    val name: String,
    val quantity: Int?,
)

@Serializable
private data class BaseAllocationDto(
    val mode: String,
    val shares: List<BaseParticipantShareDto>,
)

@Serializable
private data class BaseParticipantShareDto(
    val participantId: String,
    val amountMinor: Long,
)

@Serializable
private data class ReceiptItemDto(
    val id: String,
    val name: String,
    val quantity: Int,
    val unitPriceMinor: Long,
    val totalPriceMinor: Long,
)

@Serializable
private data class ReceiptFeeDto(
    val id: String,
    val type: String,
    val label: String,
    val amountMinor: Long,
)

@Serializable
private data class ParticipantDto(
    val id: String,
    val name: String,
    val displayNameSnapshot: String,
    val linkedUserId: String?,
    val source: String,
    val creationOrder: Int,
    val isSavedLocalName: Boolean,
)

@Serializable
private data class ItemAssignmentDto(
    val receiptItemId: String,
    val mode: String,
    val shares: List<ItemParticipantShareDto>,
)

@Serializable
private data class ItemParticipantShareDto(
    val participantId: String,
    val amountMinor: Long,
    val quantity: Int?,
    val percentageBasisPoints: Int?,
)

@Serializable
private data class FeeAllocationDto(
    val feeId: String,
    val mode: String,
    val shares: List<FeeParticipantShareDto>,
)

@Serializable
private data class FeeParticipantShareDto(
    val participantId: String,
    val amountMinor: Long,
)

@Serializable
private data class ExpenseSummaryDto(
    val receiptTotalMinor: Long,
    val participantSummaries: List<ParticipantExpenseSummaryDto>,
    val settlementRows: List<SettlementRowDto>,
)

@Serializable
private data class ParticipantExpenseSummaryDto(
    val participantId: String,
    val assignedItemTotalMinor: Long,
    val allocatedFeeTotalMinor: Long,
    val discountCreditTotalMinor: Long,
    val shareMinor: Long,
    val paidMinor: Long,
    val netBalanceMinor: Long,
    val baseShareMinor: Long? = null,
)

@Serializable
private data class SettlementRowDto(
    val fromParticipantId: String,
    val toParticipantId: String,
    val amountMinor: Long,
)

@Serializable
private data class SaveExpenseResponseDto(
    val expenseId: String,
    val shareId: String,
    val shareUrl: String,
)

@Serializable
private data class SavedExpenseResponseDto(
    val expenseId: String,
    val createdAt: String,
    val role: String,
    val snapshot: SaveExpenseRequestDto,
)

private fun SavedExpenseResponseDto.toDomain(): SavedExpense {
    val assignmentShares = snapshot.itemAssignments.associateBy { it.receiptItemId }
    val feeShares = snapshot.feeAllocations.associateBy { it.feeId }
    return SavedExpense(
        expenseId = ExpenseId(expenseId),
        createdAtEpochMillis = Instant.parse(createdAt).toEpochMilli(),
        role = SavedExpenseRole.valueOf(role),
        snapshot = SavedExpenseSnapshot(
            title = snapshot.title,
            transactionDate = snapshot.receipt.transactionDate,
            currency = snapshot.receipt.currency,
            total = com.dps.setry.domain.receipt.api.MoneyMinor(snapshot.receipt.totalMinor),
            payerParticipantId = snapshot.payerParticipantId,
            participants = snapshot.participants.map {
                SavedExpenseParticipant(it.id, it.displayNameSnapshot)
            },
            items = snapshot.receipt.items.map { item ->
                SavedExpenseLine(
                    id = item.id,
                    label = item.name,
                    amount = com.dps.setry.domain.receipt.api.MoneyMinor(item.totalPriceMinor),
                    allocationMode = assignmentShares[item.id]?.mode,
                    shares = assignmentShares[item.id]?.shares.orEmpty().map {
                        SavedExpenseShare(it.participantId, com.dps.setry.domain.receipt.api.MoneyMinor(it.amountMinor))
                    },
                )
            },
            descriptiveItems = snapshot.receipt.descriptiveItems.orEmpty().map { item ->
                SavedExpenseDescription(item.id, item.name, item.quantity)
            },
            baseShares = snapshot.baseAllocation?.shares.orEmpty().map { share ->
                SavedExpenseShare(
                    share.participantId,
                    com.dps.setry.domain.receipt.api.MoneyMinor(share.amountMinor),
                )
            },
            fees = snapshot.receipt.fees.map { fee ->
                SavedExpenseLine(
                    id = fee.id,
                    label = fee.label,
                    amount = com.dps.setry.domain.receipt.api.MoneyMinor(fee.amountMinor),
                    allocationMode = feeShares[fee.id]?.mode,
                    shares = feeShares[fee.id]?.shares.orEmpty().map {
                        SavedExpenseShare(it.participantId, com.dps.setry.domain.receipt.api.MoneyMinor(it.amountMinor))
                    },
                )
            },
            participantSummaries = snapshot.summary.participantSummaries.map {
                SavedParticipantSummary(
                    participantId = it.participantId,
                    baseShare = com.dps.setry.domain.receipt.api.MoneyMinor(it.baseShareMinor ?: 0L),
                    itemTotal = com.dps.setry.domain.receipt.api.MoneyMinor(it.assignedItemTotalMinor),
                    feeTotal = com.dps.setry.domain.receipt.api.MoneyMinor(it.allocatedFeeTotalMinor),
                    discountCredit = com.dps.setry.domain.receipt.api.MoneyMinor(it.discountCreditTotalMinor),
                    totalShare = com.dps.setry.domain.receipt.api.MoneyMinor(it.shareMinor),
                    paid = com.dps.setry.domain.receipt.api.MoneyMinor(it.paidMinor),
                    netBalance = com.dps.setry.domain.receipt.api.MoneyMinor(it.netBalanceMinor),
                )
            },
            settlements = snapshot.summary.settlementRows.map {
                SavedSettlement(
                    it.fromParticipantId,
                    it.toParticipantId,
                    com.dps.setry.domain.receipt.api.MoneyMinor(it.amountMinor),
                )
            },
        ),
    )
}

@Serializable
private data class ExpenseProblemDto(
    val error: ExpenseProblemErrorDto,
)

@Serializable
private data class ExpenseProblemErrorDto(
    val code: String,
    val details: ExpenseProblemDetailsDto? = null,
)

@Serializable
private data class ExpenseProblemDetailsDto(
    val participantRefs: List<String> = emptyList(),
)

private fun WorkerNetworkError.invalidLinkedParticipants(json: Json): ExpenseSaveResult.InvalidLinkedParticipants? {
    if (this !is WorkerNetworkError.HttpFailure || statusCode != 409) return null
    val problem = runCatching { json.decodeFromString<ExpenseProblemDto>(body) }.getOrNull() ?: return null
    if (problem.error.code != "LINKED_PARTICIPANT_NOT_ELIGIBLE") return null
    return ExpenseSaveResult.InvalidLinkedParticipants(
        participantIds = problem.error.details.orEmptyRefs().map(::ParticipantId).toSet(),
    )
}

private fun ExpenseProblemDetailsDto?.orEmptyRefs(): List<String> = this?.participantRefs.orEmpty()
