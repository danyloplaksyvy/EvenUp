package com.dps.setry.data.balance.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.PaymentStatus
import com.dps.setry.domain.balance.api.RecordPaymentCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerBalanceRepositoryTest {
    private val owner = UserId("owner")
    private val friendId = "22222222-2222-4222-8222-222222222222"

    @Test
    fun `refresh decodes balances and shares them through the cache`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"displayCurrency":"EUR","rateDate":"2026-12-15","friends":[
              {"userId":"$friendId","displayName":"Jaime","username":"jaime","avatarAvailable":true,
               "lastExpenseTitle":"Taxi","balances":[{"currency":"USD","amountMinor":-2400}],
               "total":{"currency":"EUR","amountMinor":-2045,"approximate":true}}],
             "overall":{"currency":"EUR","owedToYouMinor":0,"youOweMinor":2045,"approximate":true}}
            """,
        )
        val repository = WorkerBalanceRepository(client, enabled = true)

        val result = repository.refresh(owner, "EUR")

        assertEquals("/v2/balances?currency=EUR", client.paths.single())
        val overview = (result as BalanceResult.Success).value
        val jaime = overview.friends.single()
        assertEquals(listOf(CurrencyAmount("USD", -2400)), jaime.balances)
        assertEquals(ConvertedTotal("EUR", -2045, approximate = true), jaime.total)
        assertEquals(2045L, overview.overall?.youOweMinor)
        assertEquals(overview, repository.observeOverview(owner).first())
    }

    @Test
    fun `ledger maps expenses and payments newest first`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"friend":{"userId":"$friendId","displayName":"Jaime","username":"jaime"},
             "displayCurrency":"USD","balances":[{"currency":"USD","amountMinor":-2400}],"total":null,
             "nextReminderAt":"2026-12-17T10:00:00Z",
             "entries":[
               {"kind":"PAYMENT","id":"p1","direction":"THEY_PAID","recordedByYou":false,"amountMinor":1550,
                "currency":"USD","method":"BANK_TRANSFER","status":"CONFIRMED","occurredAt":"2026-10-18T10:00:00Z"},
               {"kind":"EXPENSE","id":"e1","title":"Taxi","date":"2026-12-14","currency":"USD","amountMinor":-2400,
                "occurredAt":"2026-12-14T10:00:00Z"},
               {"kind":"SOMETHING_NEW","id":"x","currency":"USD","amountMinor":0,"occurredAt":"2026-12-14T10:00:00Z"}]}
            """,
        )

        val ledger = (WorkerBalanceRepository(client, enabled = true).ledger(owner, UserId(friendId), "USD") as BalanceResult.Success).value

        assertEquals(2, ledger.entries.size)
        val payment = ledger.entries[0] as LedgerEntry.Payment
        assertEquals(PaymentDirection.TheyPaid, payment.direction)
        assertEquals(PaymentMethod.BankTransfer, payment.method)
        assertEquals(PaymentStatus.Confirmed, payment.status)
        assertEquals("Taxi", (ledger.entries[1] as LedgerEntry.Expense).title)
        assertEquals(java.time.Instant.parse("2026-12-17T10:00:00Z").toEpochMilli(), ledger.nextReminderAtEpochMillis)
        // The friend doesn't owe the user here (negative balance), so no reminder is offered.
        assertEquals(false, ledger.friendOwesYou)
    }

    @Test
    fun `recording a payment sends one idempotent request`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """{"payment":{"kind":"PAYMENT","id":"p2","direction":"YOU_PAID","recordedByYou":true,"amountMinor":2400,
                "currency":"USD","method":"CASH","status":"RECORDED","occurredAt":"2026-12-15T10:00:00Z"}}""",
        )
        val repository = WorkerBalanceRepository(client, enabled = true, idempotencyKey = { "key-1" })

        val result = repository.recordPayment(
            owner,
            RecordPaymentCommand(UserId(friendId), PaymentDirection.YouPaid, 2400, "USD", PaymentMethod.Cash, "EUR"),
        )

        assertTrue(result is BalanceResult.Success)
        assertEquals("POST /v2/payments", client.sent.single().first)
        assertEquals(mapOf("Idempotency-Key" to "key-1"), client.headers.single())
        assertTrue(client.bodies.single()!!.contains("\"direction\":\"YOU_PAID\""))
        assertTrue(client.bodies.single()!!.contains("\"displayCurrency\":\"EUR\""))
    }

    @Test
    fun `server refusals map to clear failures`() = runTest {
        val client = FakeClient()
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(409, """{"error":{"code":"PAYMENT_EXCEEDS_BALANCE"}}"""))
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(409, """{"error":{"code":"PAYMENT_ALREADY_RESOLVED"}}"""))
        client.results += WorkerApiResult.Failure(WorkerNetworkError.ConnectionFailed)
        val repository = WorkerBalanceRepository(client, enabled = true)
        val command = RecordPaymentCommand(UserId(friendId), PaymentDirection.YouPaid, 9999, "USD", PaymentMethod.Cash, null)

        assertEquals(BalanceResult.Failure(BalanceFailure.ExceedsBalance), repository.recordPayment(owner, command))
        assertEquals(
            BalanceResult.Failure(BalanceFailure.AlreadyResolved),
            repository.changePayment(owner, "33333333-3333-4333-8333-333333333333", PaymentAction.Undo),
        )
        assertEquals(BalanceResult.Failure(BalanceFailure.Offline), repository.refresh(owner, "USD"))
        assertEquals("POST /v2/payments/33333333-3333-4333-8333-333333333333/undo", client.sent[1].first)
    }

    @Test
    fun `contact matching drops anything that is not a hash and skips empty requests`() = runTest {
        val client = FakeClient()
        val repository = WorkerBalanceRepository(client, enabled = true)

        assertEquals(BalanceResult.Success(emptyList<Any>()), repository.match(listOf("person@example.com")))
        assertTrue(client.sent.isEmpty())

        client.results += ok("""{"matches":[{"userId":"$friendId","displayName":"Jaime","username":"jaime","isFriend":false}]}""")
        val result = repository.match(listOf("a".repeat(64), "a".repeat(64), "nope"))
        assertEquals(1, (result as BalanceResult.Success).value.size)
        assertEquals("""{"emailHashes":["${"a".repeat(64)}"]}""", client.bodies.single())
    }

    @Test
    fun `nothing is sent while the feature is off`() = runTest {
        val client = FakeClient()
        val repository = WorkerBalanceRepository(client, enabled = false)

        assertEquals(BalanceResult.Failure(BalanceFailure.Unavailable), repository.refresh(owner, "USD"))
        assertTrue(client.paths.isEmpty())
    }

    @Test
    fun `reminders and push devices use their routes and map refusals`() = runTest {
        val client = FakeClient()
        client.results += ok("""{"reminder":{"sentAt":"2026-12-16T10:00:00Z","nextReminderAt":"2026-12-17T10:00:00Z"}}""")
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(429, """{"error":{"code":"REMINDER_TOO_SOON"}}"""))
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(409, """{"error":{"code":"NOTHING_OWED"}}"""))
        client.results += ok("""{"registered":true}""")
        val repository = WorkerBalanceRepository(client, enabled = true)
        val friend = UserId(friendId)

        assertEquals(
            BalanceResult.Success(java.time.Instant.parse("2026-12-17T10:00:00Z").toEpochMilli()),
            repository.sendReminder(owner, friend),
        )
        assertEquals("POST /v2/balances/$friendId/reminders", client.sent[0].first)
        assertEquals(BalanceResult.Failure(BalanceFailure.RateLimited), repository.sendReminder(owner, friend))
        assertEquals(BalanceResult.Failure(BalanceFailure.NothingOwed), repository.sendReminder(owner, friend))

        val device = "44444444-4444-4444-8444-444444444444"
        assertTrue(repository.register(device, "fcm-token") is BalanceResult.Success)
        assertEquals("PUT /v2/push-devices/$device", client.sent[3].first)
        assertEquals("""{"fcmToken":"fcm-token"}""", client.bodies[3])
    }

    private fun ok(body: String) = WorkerApiResult.Success(WorkerApiResponse(200, body.trimIndent()))

    private class FakeClient : AuthenticatedWorkerApiClient {
        val results = ArrayDeque<WorkerApiResult>()
        val paths = mutableListOf<String>()
        val sent = mutableListOf<Pair<String, String?>>()
        val bodies = mutableListOf<String?>()
        val headers = mutableListOf<Map<String, String>>()

        override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
            paths += path
            return results.removeFirst()
        }

        override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>): WorkerApiResult {
            sent += "$method $path" to body
            bodies += body
            this.headers += headers
            return results.removeFirst()
        }

        override suspend fun sendBytes(
            method: String,
            path: String,
            body: ByteArray,
            contentType: String,
            headers: Map<String, String>,
        ): WorkerApiResult = error("not used")
    }
}
