package com.dps.setry.data.expense.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerBinaryResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.expense.api.ExpenseDataException
import com.dps.setry.data.expense.api.ExpenseSaveResult
import com.dps.setry.data.expense.api.ExpenseSaveTarget
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.sharing.impl.DefaultShareLinkResponseMapper
import com.dps.setry.domain.expense.api.ExpenseBaseAllocation
import com.dps.setry.domain.expense.api.ExpenseBaseAllocationMode
import com.dps.setry.domain.expense.api.ExpenseBaseParticipantShare
import com.dps.setry.domain.expense.api.ExpenseDraftId
import com.dps.setry.domain.expense.api.ExpenseSummary
import com.dps.setry.domain.expense.api.FeeAllocation
import com.dps.setry.domain.expense.api.FeeAllocationMode
import com.dps.setry.domain.expense.api.FeeParticipantShare
import com.dps.setry.domain.expense.api.FinalizedExpensePayload
import com.dps.setry.domain.expense.api.ItemAssignment
import com.dps.setry.domain.expense.api.ItemAssignmentMode
import com.dps.setry.domain.expense.api.ItemParticipantShare
import com.dps.setry.domain.expense.api.ParticipantExpenseSummary
import com.dps.setry.domain.expense.api.SettlementRow
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.receipt.api.CurrencyCode
import com.dps.setry.domain.receipt.api.DescriptiveExpenseItem
import com.dps.setry.domain.receipt.api.ExpensePricingMode
import com.dps.setry.domain.receipt.api.FeeId
import com.dps.setry.domain.receipt.api.FeeType
import com.dps.setry.domain.receipt.api.MoneyMinor
import com.dps.setry.domain.receipt.api.Quantity
import com.dps.setry.domain.receipt.api.Receipt
import com.dps.setry.domain.receipt.api.ReceiptFee
import com.dps.setry.domain.receipt.api.ReceiptItem
import com.dps.setry.domain.receipt.api.ReceiptItemId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import com.dps.setry.domain.expenseinput.api.AiExpenseSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerExpenseRepositoryTest {
    @Test
    fun `save finalized expense posts to worker and maps share link response`() = runBlocking {
        val worker = FakeWorkerApiClient(
            responseBody = """
                {
                  "expenseId": "expense_123",
                  "shareId": "A8xQ2Lm9",
                  "shareUrl": "https://setry.example/e/A8xQ2Lm9"
                }
            """.trimIndent(),
        )
        val repository = WorkerExpenseRepository(worker, DefaultShareLinkResponseMapper())

        val result = repository.saveFinalizedExpense(finalizedPayload())

        assertEquals("expense_123", result.expenseId.value)
        assertEquals("A8xQ2Lm9", result.shareLink.shareId)
        assertEquals("https://setry.example/e/A8xQ2Lm9", result.shareLink.publicUrl)
        assertEquals("/v1/expenses", worker.lastPath)
        assertTrue(worker.lastBody.contains(""""schemaVersion":1"""))
        assertTrue(worker.lastBody.contains(""""payerParticipantId":"p1""""))
        assertTrue(worker.lastBody.contains(""""subtotalMinor":1000"""))
    }

    @Test
    fun `save finalized expense includes guest passcode when present`() = runBlocking {
        val worker = FakeWorkerApiClient(
            responseBody = """
                {
                  "expenseId": "expense_123",
                  "shareId": "A8xQ2Lm9",
                  "shareUrl": "https://setry.example/e/A8xQ2Lm9"
                }
            """.trimIndent(),
        )
        val repository = WorkerExpenseRepository(worker, DefaultShareLinkResponseMapper())

        repository.saveFinalizedExpense(finalizedPayload().copy(guestPasscode = "KTRQ"))

        assertTrue(worker.lastBody.contains(""""guestAccess":{"passcode":"KTRQ"}"""))
    }

    @Test
    fun `total-only expense uses schema v2 and clears AI session after successful save`() = runBlocking {
        val worker = FakeWorkerApiClient(
            """{"expenseId":"expense_123","shareId":"A8xQ2Lm9","shareUrl":"https://setry.example/e/A8xQ2Lm9"}""",
        )
        val aiSession = FakeAiExpenseSessionRepository()
        val repository = WorkerExpenseRepository(
            workerApiClient = worker,
            shareLinkResponseMapper = DefaultShareLinkResponseMapper(),
            aiSessionRepository = aiSession,
        )
        val participants = finalizedPayload().participants
        val baseAllocation = ExpenseBaseAllocation(
            ExpenseBaseAllocationMode.Equal,
            listOf(
                ExpenseBaseParticipantShare(ParticipantId("p1"), MoneyMinor(501)),
                ExpenseBaseParticipantShare(ParticipantId("p2"), MoneyMinor(500)),
            ),
        )
        val payload = finalizedPayload().copy(
            receipt = finalizedPayload().receipt.copy(
                items = emptyList(),
                descriptiveItems = listOf(DescriptiveExpenseItem(ReceiptItemId("detail-1"), "Coffee")),
                fees = emptyList(),
                subtotal = MoneyMinor(1_001),
                total = MoneyMinor(1_001),
                pricingMode = ExpensePricingMode.TotalOnly,
            ),
            itemAssignments = emptyList(),
            feeAllocations = emptyList(),
            baseAllocation = baseAllocation,
            summary = ExpenseSummary(
                receiptTotal = MoneyMinor(1_001),
                participantSummaries = participants.mapIndexed { index, participant ->
                    val base = if (index == 0) 501L else 500L
                    ParticipantExpenseSummary(
                        participant.id,
                        MoneyMinor.Zero,
                        MoneyMinor.Zero,
                        MoneyMinor(base),
                        if (index == 0) MoneyMinor(1_001) else MoneyMinor.Zero,
                        if (index == 0) MoneyMinor(500) else MoneyMinor(-500),
                        baseShare = MoneyMinor(base),
                    )
                },
                settlementRows = listOf(SettlementRow(ParticipantId("p2"), ParticipantId("p1"), MoneyMinor(500))),
            ),
        )

        repository.saveFinalizedExpense(payload)

        assertTrue(worker.lastBody.contains("\"schemaVersion\":2"))
        assertTrue(worker.lastBody.contains("\"pricingMode\":\"TOTAL_ONLY\""))
        assertTrue(worker.lastBody.contains("\"descriptiveItems\""))
        assertTrue(worker.lastBody.contains("\"baseAllocation\""))
        assertTrue(worker.lastBody.contains("\"baseShareMinor\":501"))
        assertTrue(aiSession.cleared)
    }

    @Test
    fun `invalid share link response produces controlled error`() {
        val repository = WorkerExpenseRepository(
            FakeWorkerApiClient("""{"expenseId":"","shareId":"","shareUrl":""}"""),
            DefaultShareLinkResponseMapper(),
        )

        assertThrows(ExpenseDataException::class.java) {
            runBlocking {
                repository.saveFinalizedExpense(finalizedPayload())
            }
        }
    }

    @Test
    fun `authenticated target uses v2 client and linked participant snapshot`() = runBlocking {
        val authenticated = FakeAuthenticatedWorkerApiClient(
            WorkerApiResult.Success(
                WorkerApiResponse(
                    201,
                    """{"expenseId":"expense-v2","shareId":"ShareV2001","shareUrl":"https://setry.app/e/ShareV2001"}""",
                ),
            ),
        )
        val repository = WorkerExpenseRepository(
            workerApiClient = FakeWorkerApiClient("""{"expenseId":"v1","shareId":"ShareV1001","shareUrl":"https://setry.app/e/ShareV1001"}"""),
            shareLinkResponseMapper = DefaultShareLinkResponseMapper(),
            authenticatedWorkerApiClient = authenticated,
            v2Enabled = true,
            idempotencyKeyFactory = { "expense-test-key" },
        )
        val payload = finalizedPayload().copy(
            guestPasscode = "KTRQ",
            participants = listOf(
                Participant(
                    id = ParticipantId("p1"),
                    displayNameSnapshot = "Anna",
                    creationOrder = 0,
                    linkedUserId = UserId("11111111-1111-4111-8111-111111111111"),
                    source = ParticipantSource.SELF,
                ),
                Participant(
                    id = ParticipantId("p2"),
                    displayNameSnapshot = "Ben",
                    creationOrder = 1,
                    linkedUserId = UserId("22222222-2222-4222-8222-222222222222"),
                    source = ParticipantSource.FRIEND,
                ),
            ),
        )

        val result = repository.saveFinalizedExpense(payload, ExpenseSaveTarget.AuthenticatedV2)

        assertTrue(result is ExpenseSaveResult.Saved)
        assertEquals("/v2/expenses", authenticated.lastPath)
        assertEquals("expense-test-key", authenticated.lastHeaders["Idempotency-Key"])
        assertTrue(authenticated.lastBody.orEmpty().contains("\"linkedUserId\":\"22222222-2222-4222-8222-222222222222\""))
        assertTrue(authenticated.lastBody.orEmpty().contains("\"displayNameSnapshot\":\"Ben\""))
        assertTrue(authenticated.lastBody.orEmpty().contains("\"source\":\"FRIEND\""))
    }

    @Test
    fun `a group expense sends its group and group members on v2, and v1 never sends a group`() = runBlocking {
        val authenticated = FakeAuthenticatedWorkerApiClient(
            WorkerApiResult.Success(
                WorkerApiResponse(201, """{"expenseId":"e","shareId":"ShareV2002","shareUrl":"https://setry.app/e/ShareV2002"}"""),
            ),
        )
        val anonymous = FakeWorkerApiClient("""{"expenseId":"v1","shareId":"ShareV1002","shareUrl":"https://setry.app/e/ShareV1002"}""")
        val repository = WorkerExpenseRepository(
            workerApiClient = anonymous,
            shareLinkResponseMapper = DefaultShareLinkResponseMapper(),
            authenticatedWorkerApiClient = authenticated,
            v2Enabled = true,
        )
        val payload = finalizedPayload().copy(
            groupId = "33333333-3333-4333-8333-333333333333",
            participants = listOf(
                Participant(ParticipantId("p1"), "Anna", 0, UserId("11111111-1111-4111-8111-111111111111"), ParticipantSource.SELF),
                Participant(ParticipantId("p2"), "Cleo", 1, UserId("44444444-4444-4444-8444-444444444444"), ParticipantSource.GROUP_MEMBER),
            ),
        )

        repository.saveFinalizedExpense(payload, ExpenseSaveTarget.AuthenticatedV2)
        repository.saveFinalizedExpense(finalizedPayload().copy(groupId = "33333333-3333-4333-8333-333333333333"), ExpenseSaveTarget.AnonymousV1)

        assertTrue(authenticated.lastBody.orEmpty().contains("\"groupId\":\"33333333-3333-4333-8333-333333333333\""))
        assertTrue(authenticated.lastBody.orEmpty().contains("\"source\":\"GROUP_MEMBER\""))
        assertFalse(anonymous.lastBody.contains("groupId"))
    }

    @Test
    fun `authenticated target maps invalid linked participant refs without leaking user ids`() = runBlocking {
        val authenticated = FakeAuthenticatedWorkerApiClient(
            WorkerApiResult.Failure(
                WorkerNetworkError.HttpFailure(
                    409,
                    """{"error":{"code":"LINKED_PARTICIPANT_NOT_ELIGIBLE","details":{"participantRefs":["p2"]}}}""",
                ),
            ),
        )
        val repository = WorkerExpenseRepository(
            workerApiClient = FakeWorkerApiClient("{}"),
            shareLinkResponseMapper = DefaultShareLinkResponseMapper(),
            authenticatedWorkerApiClient = authenticated,
            v2Enabled = true,
        )

        val result = repository.saveFinalizedExpense(finalizedPayload(), ExpenseSaveTarget.AuthenticatedV2)

        assertEquals(
            setOf(ParticipantId("p2")),
            (result as ExpenseSaveResult.InvalidLinkedParticipants).participantIds,
        )
    }

    @Test
    fun `authenticated detail maps exact total-only snapshot without guest credentials`() = runBlocking {
        val authenticated = FakeAuthenticatedWorkerApiClient(
            WorkerApiResult.Success(
                WorkerApiResponse(
                    200,
                    """{
                      "expenseId":"11111111-1111-4111-8111-111111111111",
                      "createdAt":"2026-08-13T10:00:00Z",
                      "role":"PARTICIPANT",
                      "snapshot":{
                        "schemaVersion":2,
                        "title":"Coffee",
                        "receipt":{
                          "merchantName":"Coffee","transactionDate":"2026-08-13","currency":"EUR",
                          "items":[],"fees":[],"subtotalMinor":1001,"totalMinor":1001,
                          "pricingMode":"TOTAL_ONLY",
                          "descriptiveItems":[{"id":"detail-1","name":"Coffee and cake","quantity":2}]
                        },
                        "participants":[
                          {"id":"p1","name":"Anna","displayNameSnapshot":"Anna","linkedUserId":null,"source":"SELF","creationOrder":0,"isSavedLocalName":false},
                          {"id":"p2","name":"Ben","displayNameSnapshot":"Ben","linkedUserId":null,"source":"FRIEND","creationOrder":1,"isSavedLocalName":false}
                        ],
                        "payerParticipantId":"p1","itemAssignments":[],"feeAllocations":[],
                        "summary":{"receiptTotalMinor":1001,"participantSummaries":[
                          {"participantId":"p1","assignedItemTotalMinor":0,"allocatedFeeTotalMinor":0,"discountCreditTotalMinor":0,"shareMinor":501,"paidMinor":1001,"netBalanceMinor":500,"baseShareMinor":501},
                          {"participantId":"p2","assignedItemTotalMinor":0,"allocatedFeeTotalMinor":0,"discountCreditTotalMinor":0,"shareMinor":500,"paidMinor":0,"netBalanceMinor":-500,"baseShareMinor":500}
                        ],"settlementRows":[{"fromParticipantId":"p2","toParticipantId":"p1","amountMinor":500}]},
                        "baseAllocation":{"mode":"EQUAL","shares":[
                          {"participantId":"p1","amountMinor":501},{"participantId":"p2","amountMinor":500}
                        ]}
                      }
                    }""".trimIndent(),
                ),
            ),
        )
        val repository = WorkerExpenseRepository(
            workerApiClient = FakeWorkerApiClient("{}"),
            shareLinkResponseMapper = DefaultShareLinkResponseMapper(),
            authenticatedWorkerApiClient = authenticated,
            v2Enabled = true,
        )

        val expense = repository.getExpense("11111111-1111-4111-8111-111111111111")

        assertEquals("/v2/expenses/11111111-1111-4111-8111-111111111111", authenticated.lastPath)
        assertEquals(1_001L, expense.snapshot.total.value)
        assertEquals(listOf(501L, 500L), expense.snapshot.baseShares.map { it.amount.value })
        assertEquals("Coffee and cake", expense.snapshot.descriptiveItems.single().label)
        assertEquals(501L, expense.snapshot.participantSummaries.first().baseShare.value)
        assertEquals(500L, expense.snapshot.settlements.single().amount.value)
    }

    private fun finalizedPayload(): FinalizedExpensePayload = FinalizedExpensePayload(
        draftId = ExpenseDraftId("draft-1"),
        receipt = Receipt(
            merchantName = "Cafe",
            currencyCode = CurrencyCode("USD"),
            items = listOf(
                ReceiptItem(ReceiptItemId("item-1"), "Meal", Quantity(1), MoneyMinor(1_000), MoneyMinor(1_000)),
            ),
            fees = listOf(ReceiptFee(FeeId("fee-1"), FeeType.Tax, "Tax", MoneyMinor(200))),
            subtotal = MoneyMinor(1_000),
            total = MoneyMinor(1_200),
        ),
        participants = listOf(
            Participant(ParticipantId("p1"), "Anna", 0),
            Participant(ParticipantId("p2"), "Ben", 1),
        ),
        payerId = ParticipantId("p1"),
        itemAssignments = listOf(
            ItemAssignment(
                receiptItemId = ReceiptItemId("item-1"),
                mode = ItemAssignmentMode.SharedEqual,
                shares = listOf(
                    ItemParticipantShare(ParticipantId("p1"), MoneyMinor(500)),
                    ItemParticipantShare(ParticipantId("p2"), MoneyMinor(500)),
                ),
            ),
        ),
        feeAllocations = listOf(
            FeeAllocation(
                feeId = FeeId("fee-1"),
                mode = FeeAllocationMode.Equal,
                shares = listOf(
                    FeeParticipantShare(ParticipantId("p1"), MoneyMinor(100)),
                    FeeParticipantShare(ParticipantId("p2"), MoneyMinor(100)),
                ),
            ),
        ),
        summary = ExpenseSummary(
            receiptTotal = MoneyMinor(1_200),
            participantSummaries = listOf(
                ParticipantExpenseSummary(
                    participantId = ParticipantId("p1"),
                    assignedItemTotal = MoneyMinor(500),
                    allocatedFeeTotal = MoneyMinor(100),
                    personShare = MoneyMinor(600),
                    amountPaid = MoneyMinor(1_200),
                    netBalance = MoneyMinor(600),
                ),
                ParticipantExpenseSummary(
                    participantId = ParticipantId("p2"),
                    assignedItemTotal = MoneyMinor(500),
                    allocatedFeeTotal = MoneyMinor(100),
                    personShare = MoneyMinor(600),
                    amountPaid = MoneyMinor.Zero,
                    netBalance = MoneyMinor(-600),
                ),
            ),
            settlementRows = listOf(
                SettlementRow(
                    fromParticipantId = ParticipantId("p2"),
                    toParticipantId = ParticipantId("p1"),
                    amount = MoneyMinor(600),
                ),
            ),
        ),
    )

    private class FakeWorkerApiClient(
        private val responseBody: String,
    ) : WorkerApiClient {
        var lastPath: String = ""
        var lastBody: String = ""

        override suspend fun get(path: String): WorkerApiResult = error("Not used.")

        override suspend fun postJson(
            path: String,
            body: String,
            headers: Map<String, String>,
        ): WorkerApiResult {
            lastPath = path
            lastBody = body
            return WorkerApiResult.Success(WorkerApiResponse(201, responseBody))
        }
    }

    private class FakeAiExpenseSessionRepository : AiExpenseSessionRepository {
        var cleared = false
        override val session: Flow<AiExpenseSession?> = flowOf(null)
        override suspend fun getSession(): AiExpenseSession? = null
        override suspend fun saveSession(session: AiExpenseSession) = Unit
        override suspend fun clearSession() { cleared = true }
    }

    private class FakeAuthenticatedWorkerApiClient(
        private val result: WorkerApiResult,
    ) : AuthenticatedWorkerApiClient {
        var lastPath: String = ""
        var lastBody: String? = null
        var lastHeaders: Map<String, String> = emptyMap()

        override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
            lastPath = path
            return result
        }

        override suspend fun sendJson(
            method: String,
            path: String,
            body: String?,
            headers: Map<String, String>,
        ): WorkerApiResult {
            lastPath = path
            lastBody = body
            lastHeaders = headers
            return result
        }

        override suspend fun sendBytes(
            method: String,
            path: String,
            body: ByteArray,
            contentType: String,
            headers: Map<String, String>,
        ): WorkerApiResult = error("Not used.")

        override suspend fun getBinary(path: String): WorkerBinaryResult = error("Not used.")
    }
}
